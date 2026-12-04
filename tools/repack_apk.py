"""Replace the original APK's DEX and version metadata before signing."""

import argparse
from copy import copy
from pathlib import Path
from struct import error as StructError
from struct import pack_into, unpack_from
from zipfile import BadZipFile, ZipFile


ANDROID = "http://schemas.android.com/apk/res/android"
ORIGINAL_PACKAGE = "com.mokui.buplife"
ORIGINAL_VERSION = (2, "1.1.0")
UPDATED_VERSION = (13, "1.3.3")
PREVIEW_PACKAGE = "com.mokui.buplife.preview"
PREVIEW_LABEL = "BUPT生活（预览）"
NO_STRING = 0xFFFFFFFF


def chunk(data, start, limit):
    if start + 8 > limit:
        raise ValueError("Truncated binary XML chunk")
    kind, header_size, size = unpack_from("<HHI", data, start)
    end = start + size
    if header_size < 8 or size < header_size or end > limit:
        raise ValueError("Invalid binary XML chunk size")
    return kind, header_size, end


def string_length(data, start, unit):
    """Read Android string pool lengths of one or two UTF-8/UTF-16 units."""
    integer = "<B" if unit == 1 else "<H"
    high_bit = 0x80 if unit == 1 else 0x8000
    length = unpack_from(integer, data, start)[0]
    start += unit
    if length & high_bit:
        low = unpack_from(integer, data, start)[0]
        length = ((length & (high_bit - 1)) << (unit * 8)) | low
        start += unit
    return length, start


def read_strings(data, offset, header_size, end):
    if header_size < 28:
        raise ValueError("Invalid binary XML string pool header")
    count, _, flags, string_start, style_start = unpack_from("<IIIII", data, offset + 8)
    offsets = offset + header_size
    pool = offset + string_start
    pool_end = offset + style_start if style_start else end
    if not offsets + 4 * count <= pool <= pool_end <= end:
        raise ValueError("Invalid binary XML string pool offsets")

    utf8 = bool(flags & 0x100)
    unit = 1 if utf8 else 2
    encoding = "utf-8" if utf8 else "utf-16le"
    values = []
    for index in range(count):
        start = pool + unpack_from("<I", data, offsets + 4 * index)[0]
        if start + unit > pool_end:
            raise ValueError("Invalid binary XML string offset")
        length, start = string_length(data, start, unit)
        if utf8:
            length, start = string_length(data, start, unit)
        stop = start + unit * length
        if stop + unit > pool_end or data[stop:stop + unit] != bytes(unit):
            raise ValueError("Unterminated binary XML string")
        values.append((data[start:stop].decode(encoding), start, stop))
    return values, encoding


def read_element(data, base, end, strings):
    if strings is None or base + 20 > end:
        raise ValueError("Invalid binary XML start element")
    _, name, start, step, count = unpack_from("<IIHHH", data, base)
    if name >= len(strings) or start < 20 or step != 20 or base + start + count * step > end:
        raise ValueError("Invalid binary XML attribute table")
    attributes = {}
    for index in range(count):
        pos = base + start + index * step
        ns, field, raw, value_size, reserved, value_type, value = unpack_from(
            "<IIIHBBI", data, pos
        )
        if field >= len(strings) or (ns != NO_STRING and ns >= len(strings)):
            raise ValueError("Invalid binary XML attribute identifier")
        if value_size != 8 or reserved:
            raise ValueError("Invalid binary XML attribute value")
        namespace = None if ns == NO_STRING else strings[ns][0]
        key = (namespace, strings[field][0])
        if key in attributes:
            raise ValueError("Duplicate binary XML attribute")
        attributes[key] = (pos + 16, raw, value_type, value)
    return strings[name][0], attributes


def parse_manifest(data):
    kind, cursor, end = chunk(data, 0, len(data))
    if kind != 0x0003 or end != len(data):
        raise ValueError("AndroidManifest.xml is not binary XML")
    strings = None
    elements = []
    while cursor < end:
        kind, size, next_chunk = chunk(data, cursor, end)
        if kind == 0x0001:
            if strings is not None:
                raise ValueError("Unexpected second binary XML string pool")
            pool = (cursor, size, next_chunk)
            strings, encoding = read_strings(data, cursor, size, next_chunk)
        elif kind == 0x0102:
            elements.append(read_element(data, cursor + size, next_chunk, strings))
        cursor = next_chunk
    if not elements or elements[0][0] != "manifest":
        raise ValueError("Manifest root element not found")
    return elements, pool, strings, encoding


def checked_string(attributes, strings, key):
    _, raw, value_type, value = attributes[key]
    if value_type != 0x03 or value >= len(strings) or raw not in (NO_STRING, value):
        raise ValueError(f"Unexpected format for {key[1]}")
    return strings[value]


def short_pool_string(text, encoding):
    """Encode the short, fixed package, label and component names used here."""
    value = text.encode(encoding)
    units = len(text.encode("utf-16le")) // 2
    if encoding == "utf-8":
        if max(units, len(value)) >= 0x80:
            raise ValueError("Preview string too long for a short UTF-8 pool entry")
        return bytes((units, len(value))) + value + b"\x00"
    return units.to_bytes(2, "little") + value + b"\x00\x00"


def append_pool_strings(xml, pool, encoding, new_strings):
    offset, header_size, end = pool
    count, _, flags, start, styles = unpack_from("<IIIII", xml, offset + 8)
    chunk_data = xml[offset:end]
    offset_table_end = header_size + count * 4
    old_strings_end = styles if styles else len(chunk_data)
    old_strings = chunk_data[start:old_strings_end]
    added_offsets = bytearray()
    added_data = bytearray()
    for value in new_strings:
        added_offsets.extend((len(old_strings) + len(added_data)).to_bytes(4, "little"))
        added_data.extend(short_pool_string(value, encoding))
    added_data.extend(bytes(-len(added_data) % 4))

    new_pool = chunk_data[:offset_table_end] + added_offsets
    new_pool += chunk_data[offset_table_end:old_strings_end] + added_data
    new_pool += chunk_data[old_strings_end:]
    pack_into("<I", new_pool, 4, len(new_pool))
    pack_into("<I", new_pool, 8, count + len(new_strings))
    styles_start = styles + len(added_offsets) + len(added_data) if styles else 0
    pack_into("<III", new_pool, 16, flags & ~1, start + len(added_offsets), styles_start)
    updated = xml[:offset] + new_pool + xml[end:]
    pack_into("<I", updated, 4, len(updated))
    return updated


def update_preview(xml, elements, pool, strings, encoding):
    new_strings = []

    def replace(attributes, key, text):
        pos, _, _, _ = attributes[key]
        index = len(strings) + len(new_strings)
        new_strings.append(text)
        # The data field starts eight bytes after the raw string index.
        pack_into("<IHBBI", xml, pos - 8, index, 8, 0, 0x03, index)

    replace(elements[0][1], (None, "package"), PREVIEW_PACKAGE)
    application = [attrs for name, attrs in elements if name == "application"]
    if len(application) != 1 or (ANDROID, "label") not in application[0]:
        raise ValueError("Expected one application label in the manifest")
    replace(application[0], (ANDROID, "label"), PREVIEW_LABEL)

    components = {"activity", "activity-alias", "receiver", "service", "provider", "instrumentation"}
    for element, attributes in elements:
        keys = [(ANDROID, "name")] if element in components else []
        if element == "activity-alias":
            keys.append((ANDROID, "targetActivity"))
        if element == "application" and (ANDROID, "name") in attributes:
            keys.append((ANDROID, "name"))
        for key in keys:
            text = checked_string(attributes, strings, key)[0]
            if text.startswith("."):
                replace(attributes, key, ORIGINAL_PACKAGE + text)
            elif "." not in text:
                replace(attributes, key, ORIGINAL_PACKAGE + "." + text)

    return append_pool_strings(xml, pool, encoding, new_strings)


def update_manifest(data, preview=False):
    elements, pool, strings, encoding = parse_manifest(data)
    attributes = elements[0][1]
    try:
        package = checked_string(attributes, strings, (None, "package"))[0]
        name, name_start, name_end = checked_string(attributes, strings, (ANDROID, "versionName"))
        code_pos, code_raw, code_type, code = attributes[(ANDROID, "versionCode")]
    except KeyError as error:
        raise ValueError(f"Missing manifest attribute: {error.args[0][1]}") from error
    if package != ORIGINAL_PACKAGE or (code, name) != ORIGINAL_VERSION:
        raise ValueError(f"Unexpected source APK: {package} {name} ({code})")
    if code_type != 0x10 or code_raw != NO_STRING:
        raise ValueError("Unexpected format for versionCode")

    new_code, new_name = UPDATED_VERSION
    encoded_name = new_name.encode(encoding)
    if len(encoded_name) != name_end - name_start:
        raise ValueError("Version name must occupy the same number of bytes")
    updated = bytearray(data)
    updated[name_start:name_end] = encoded_name
    pack_into("<I", updated, code_pos, new_code)
    if preview:
        updated = update_preview(updated, elements, pool, strings, encoding)
    return bytes(updated)


def is_jar_signature(name):
    folder, _, filename = name.upper().rpartition("/")
    return folder == "META-INF" and (
        filename == "MANIFEST.MF"
        or filename.startswith("SIG-")
        or filename.endswith((".SF", ".RSA", ".DSA", ".EC"))
    )


def repack(original, merged_dex, unsigned, preview=False):
    dex = merged_dex.read_bytes()
    if len(dex) < 112 or not dex.startswith(b"dex\n"):
        raise ValueError("Replacement file is not a DEX")
    with ZipFile(original) as source:
        names = source.namelist()
        if len(set(names)) != len(names):
            raise ValueError("Source APK has duplicate entries")
        if "AndroidManifest.xml" not in names or "classes.dex" not in names:
            raise ValueError("Source APK is missing its manifest or DEX")
        manifest = update_manifest(source.read("AndroidManifest.xml"), preview)
        replacements = {"AndroidManifest.xml": manifest, "classes.dex": dex}
        preserved = [entry for entry in source.infolist() if not is_jar_signature(entry.filename)]

        output = unsigned.open("x+b")
        try:
            with output:
                with ZipFile(output, "w") as target:
                    target.comment = source.comment
                    for entry in preserved:
                        name = entry.filename
                        contents = replacements[name] if name in replacements else source.read(entry)
                        target.writestr(copy(entry), contents)
                with ZipFile(output) as target:
                    if target.namelist() != [entry.filename for entry in preserved]:
                        raise ValueError("Repacked APK contents differ from the expected entries")
                    for entry in preserved:
                        name = entry.filename
                        expected = replacements[name] if name in replacements else source.read(entry)
                        if target.read(name) != expected:
                            raise ValueError(f"Repacked APK changed entry unexpectedly: {name}")
        except Exception:
            unsigned.unlink(missing_ok=True)
            raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original", type=Path, help="original BUPT生活 v1.1.0 APK")
    parser.add_argument("merged_dex", type=Path, help="compiled classes.dex to insert")
    parser.add_argument("unsigned", type=Path, help="new unsigned APK output path")
    parser.add_argument("--preview", action="store_true", help="use a separate preview application ID")
    args = parser.parse_args()
    try:
        repack(args.original, args.merged_dex, args.unsigned, args.preview)
    except (BadZipFile, KeyError, OSError, StructError, ValueError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
