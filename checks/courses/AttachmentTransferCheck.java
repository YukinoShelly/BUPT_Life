package com.mokui.buplife.homework;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.cert.Certificate;
import java.util.Arrays;

import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

public final class AttachmentTransferCheck {
    public static void main(String[] args) throws Exception {
        byte[] bytes = "模拟附件文件".getBytes(StandardCharsets.UTF_8);
        URL.setURLStreamHandlerFactory(protocol -> "https".equals(protocol) ? new URLStreamHandler() {
            @Override protected URLConnection openConnection(URL url) {
                if (!"files.bupt.edu.cn".equals(url.getHost())) {
                    throw new AssertionError("Connected outside the permitted school domain");
                }
                return new FakeConnection(url, bytes);
            }
        } : null);
        URI chosen = CourseData.originalAttachmentUri(new JSONObject()
                .put("downloadUrl", "https://files.bupt.edu.cn/redirect")
                .put("url", "https://files.bupt.edu.cn/fallback"));
        require(chosen != null && "/redirect".equals(chosen.getPath()), "Prefer original download URL");
        File target = File.createTempFile("life-attachment-check", ".bin");
        try {
            AttachmentTransfer.download(chosen, target, 100);
            require(Arrays.equals(bytes, Files.readAllBytes(target.toPath())), "Exact attachment bytes saved");
            expectFailure(URI.create("https://files.bupt.edu.cn/foreign"), target, 100);
            expectFailure(URI.create("https://files.bupt.edu.cn/body"), target, 3);
        } finally {
            Files.deleteIfExists(target.toPath());
        }
        System.out.println("Attachment download, redirect and streamed size checks passed");
    }

    private static void expectFailure(URI uri, File target, long limit) throws Exception {
        try {
            AttachmentTransfer.download(uri, target, limit);
            throw new AssertionError("Unexpected attachment download");
        } catch (IOException expected) {
            // The file request should stop before a foreign host or over-limit response.
        }
    }

    private static void require(boolean result, String message) {
        if (!result) {
            throw new AssertionError(message);
        }
    }

    private static final class FakeConnection extends HttpsURLConnection {
        private final byte[] bytes;

        FakeConnection(URL url, byte[] bytes) {
            super(url);
            this.bytes = bytes;
        }

        @Override public int getResponseCode() { return "/body".equals(url.getPath()) ? 200 : 302; }
        @Override public String getHeaderField(String name) {
            return "/redirect".equals(url.getPath()) ? "/body" : "https://outside.example/body";
        }
        @Override public long getContentLengthLong() { return -1; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        @Override public String getCipherSuite() { return "mock"; }
        @Override public Certificate[] getLocalCertificates() { return null; }
        @Override public Certificate[] getServerCertificates() { return null; }
        @Override public void connect() { }
        @Override public void disconnect() { }
        @Override public boolean usingProxy() { return false; }
    }
}
