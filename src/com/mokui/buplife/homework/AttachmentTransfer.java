package com.mokui.buplife.homework;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;

import javax.net.ssl.HttpsURLConnection;

final class AttachmentTransfer {
    private AttachmentTransfer() {
    }

    static void download(URI uri, File target, long limit) throws IOException {
        URI next = uri;
        for (int hop = 0; hop < 4; hop++) {
            if (next == null || CourseData.schoolAttachmentUri(next.toString()) == null) {
                throw new IOException("Attachment left the school domain");
            }
            HttpsURLConnection connection = (HttpsURLConnection) next.toURL().openConnection();
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    next = location == null ? null : next.resolve(location);
                    continue;
                }
                if (status != 200 || connection.getContentLengthLong() > limit) {
                    throw new IOException("Attachment response unavailable");
                }
                try (InputStream input = connection.getInputStream(); OutputStream output = new FileOutputStream(target)) {
                    copy(input, output, limit);
                }
                return;
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Attachment redirected too many times");
    }

    static void copy(InputStream input, OutputStream output, long limit) throws IOException {
        byte[] buffer = new byte[16384];
        long size = 0;
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (Thread.currentThread().isInterrupted() || count > limit - size) {
                throw new IOException("Attachment cancelled or too large");
            }
            output.write(buffer, 0, count);
            size += count;
        }
    }
}
