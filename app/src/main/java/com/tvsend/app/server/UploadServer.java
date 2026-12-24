package com.tvsend.app.server;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 极简局域网 HTTP 服务：提供上传页面、接收 multipart 文件、返回 JSON 结果。
 * 仅监听局域网，单线程 accept + 线程池处理，避免引入重型依赖。
 * 上传采用流式写盘：不限制文件大小、不限制文件类型，且不占用大块内存。
 */
public final class UploadServer {

    private static final String TAG = "UploadServer";
    private static final int MAX_HEADER = 16 * 1024;   // 仅限制请求头
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final long MAX_FILE_SIZE = 500L * 1024 * 1024;   // 单文件上限 500MB
    private static final long MAX_TOTAL_SIZE = 2L * 1024 * 1024 * 1024; // 目录总量上限 2GB
    private static final Pattern FILENAME = Pattern.compile("filename=\"([^\"]*)\"");

    /** 上传完成回调（运行在 HTTP 工作线程，调用方需自行切回主线程）。 */
    public interface Callback {
        void onUploaded(String name, File file);

        void onError(String message);

        /** 浏览器端删除文件后通知电视端刷新列表。 */
        void onFilesChanged();
    }

    private final File uploadDir;
    private final Callback callback;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private ServerSocket serverSocket;
    private volatile boolean running;

    public UploadServer(File uploadDir, Callback callback) {
        this.uploadDir = uploadDir;
        this.callback = callback;
    }

    public boolean start(int port) {
        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(port));
            running = true;
            Thread acceptThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    acceptLoop();
                }
            }, "tvsend-accept");
            acceptThread.setDaemon(true);
            acceptThread.start();
            return true;
        } catch (IOException e) {
            Log.e(TAG, "start failed", e);
            return false;
        }
    }

    public void stop() {
        running = false;
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
        }
        pool.shutdownNow();
    }

    public boolean isRunning() {
        return running;
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket client = serverSocket.accept();
                pool.execute(new Runnable() {
                    @Override
                    public void run() {
                        handle(client);
                    }
                });
            } catch (IOException e) {
                if (running) {
                    Log.w(TAG, "accept: " + e.getMessage());
                }
            }
        }
    }

    private void handle(Socket socket) {
        try (socket;
             InputStream in = socket.getInputStream();
             OutputStream out = socket.getOutputStream()) {

            socket.setSoTimeout(30000);
            String header = readHeaders(in);
            if (header.isEmpty()) {
                return;
            }
            String[] lines = header.split("\r\n");
            String[] requestLine = lines[0].split(" ");
            if (requestLine.length < 2) {
                return;
            }
            String method = requestLine[0];
            String path = requestLine[1];

            long contentLength = 0;
            String contentType = "";
            for (int i = 1; i < lines.length; i++) {
                String lower = lines[i].toLowerCase(Locale.ROOT);
                if (lower.startsWith("content-length:")) {
                    try {
                        contentLength = Long.parseLong(lines[i].substring(15).trim());
                    } catch (NumberFormatException ignored) {
                        contentLength = 0;
                    }
                } else if (lower.startsWith("content-type:")) {
                    contentType = lines[i].substring(13).trim();
                }
            }

            if ("GET".equals(method)) {
                if ("/health".equals(path)) {
                    send(out, 200, "application/json; charset=utf-8", "{\"ok\":true}");
                } else if ("/list".equals(path)) {
                    send(out, 200, "application/json; charset=utf-8", listFilesJson());
                } else {
                    send(out, 200, "text/html; charset=utf-8", WebPage.html());
                }
                return;
            }

            // 删除所有文件：POST /delete-all，与电视端「删除所有文件」行为一致
            if ("POST".equals(method) && "/delete-all".equals(path)) {
                handleDeleteAll(out);
                return;
            }

            // 删除文件：POST /delete?name=xxx，name 需 URL 编码
            if ("POST".equals(method) && path.startsWith("/delete")) {
                handleDelete(out, path);
                return;
            }

            if (!"POST".equals(method) || !"/upload".equals(path)) {
                send(out, 404, "application/json; charset=utf-8", json(false, "未找到页面"));
                return;
            }
            if (contentLength <= 0
                    || !contentType.toLowerCase(Locale.ROOT).startsWith("multipart/form-data")) {
                send(out, 400, "application/json; charset=utf-8", json(false, "请求格式不正确"));
                return;
            }
            // 单文件大小预检：Content-Length 可被伪造，写盘时另有流式兜底
            if (contentLength > MAX_FILE_SIZE) {
                send(out, 413, "application/json; charset=utf-8",
                        json(false, "单个文件不能超过 500MB"));
                return;
            }

            // 业务异常在资源关闭前返回 JSON，保证浏览器能收到明确提示
            try {
                if (!uploadDir.exists() && !uploadDir.mkdirs()) {
                    throw new IOException("无法创建上传目录");
                }
                // 总量预检：目录现有大小 + 本次上传不得超过 2GB
                long used = dirTotalSize(uploadDir);
                if (used + contentLength > MAX_TOTAL_SIZE) {
                    send(out, 413, "application/json; charset=utf-8",
                            json(false, "上传目录总大小不能超过 2GB，请先清理旧文件"));
                    return;
                }
                String[] nameOut = new String[1];
                long[] consumed = new long[1];
                long size = streamPartToFile(in, contentType, uploadDir, nameOut, consumed,
                        MAX_FILE_SIZE);
                String name = nameOut[0];
                File target = new File(uploadDir, name);
                // 读完客户端剩余请求数据，避免提前关闭连接导致浏览器报连接重置
                drain(in, contentLength - consumed[0]);
                Log.i(TAG, "uploaded " + name + " (" + size + " bytes)");
                callback.onUploaded(name, target);
                send(out, 200, "application/json; charset=utf-8",
                        "{\"ok\":true,\"name\":" + quote(name) + ",\"size\":" + size + "}");
            } catch (Exception e) {
                Log.e(TAG, "upload: " + e.getMessage(), e);
                String message = e.getMessage() == null ? "" : e.getMessage();
                boolean oversized = message.contains("超过 500MB");
                send(out, oversized ? 413 : 500, "application/json; charset=utf-8",
                        json(false, oversized ? message : "服务器处理失败：" + message));
                callback.onError("上传失败：" + message);
            }
        } catch (Exception e) {
            Log.w(TAG, "handle: " + e.getMessage());
        }
    }

    /**
     * 流式读取 multipart 的文件字段并直接写盘，内存占用恒定，与文件大小无关。
     * 返回写入的字节数，文件名通过 nameOut 传出，已读字节数通过 consumed 累计。
     */
    private static long streamPartToFile(InputStream in, String contentType, File uploadDir,
                                         String[] nameOut, long[] consumed, long maxFileSize)
            throws IOException {
        int index = contentType.toLowerCase(Locale.ROOT).indexOf("boundary=");
        if (index < 0) {
            throw new IOException("缺少 multipart boundary");
        }
        String boundary = contentType.substring(index + 9).trim();
        if (boundary.length() >= 2 && boundary.startsWith("\"") && boundary.endsWith("\"")) {
            boundary = boundary.substring(1, boundary.length() - 1);
        }
        byte[] first = ("--" + boundary).getBytes(StandardCharsets.ISO_8859_1);
        byte[] headerEnd = "\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1);
        byte[] delim = ("\r\n--" + boundary).getBytes(StandardCharsets.ISO_8859_1);

        // 跳过 preamble，定位第一个 boundary
        if (readUntil(in, first, MAX_HEADER, consumed) == null) {
            throw new IOException("multipart 格式错误");
        }
        // 读该 part 的请求头，直到空行
        byte[] partHeader = readUntil(in, headerEnd, MAX_HEADER, consumed);
        if (partHeader == null) {
            throw new IOException("multipart 请求头缺失");
        }
        String headerStr = new String(partHeader, StandardCharsets.ISO_8859_1);
        if (!headerStr.toLowerCase(Locale.ROOT).contains("name=\"file\"")) {
            throw new IOException("缺少 file 字段");
        }
        Matcher matcher = FILENAME.matcher(headerStr);
        String rawName = matcher.find() ? matcher.group(1) : "";
        // 浏览器以 UTF-8 字节发送文件名，按 ISO-8859-1 读取后需转回
        String rawFilename = new String(rawName.getBytes(StandardCharsets.ISO_8859_1),
                StandardCharsets.UTF_8);
        String name = safeName(rawFilename);
        if (name.isEmpty()) {
            throw new IOException("文件名无效");
        }
        nameOut[0] = name;

        // 边读边写：保留尾部若干字节用于匹配下一轮可能跨块的 boundary
        File target = new File(uploadDir, name);
        long written = 0;
        byte[] buf = new byte[BUFFER_SIZE];
        byte[] pending = new byte[0];
        FileOutputStream fos = new FileOutputStream(target);
        boolean success = false;
        try {
            while (true) {
                int n = in.read(buf);
                if (n < 0) {
                    throw new IOException("上传数据不完整");
                }
                consumed[0] += n;
                byte[] chunk;
                if (pending.length == 0) {
                    chunk = Arrays.copyOf(buf, n);
                } else {
                    chunk = new byte[pending.length + n];
                    System.arraycopy(pending, 0, chunk, 0, pending.length);
                    System.arraycopy(buf, 0, chunk, pending.length, n);
                }
                int pos = indexOf(chunk, delim, 0);
                if (pos >= 0) {
                    if (pos > 0) {
                        if (written + pos > maxFileSize) {
                            throw new IOException("文件超过 500MB 限制");
                        }
                        fos.write(chunk, 0, pos);
                        written += pos;
                    }
                    break;
                }
                int keep = Math.min(delim.length - 1, chunk.length);
                int safe = chunk.length - keep;
                if (safe > 0) {
                    if (written + safe > maxFileSize) {
                        throw new IOException("文件超过 500MB 限制");
                    }
                    fos.write(chunk, 0, safe);
                    written += safe;
                }
                pending = Arrays.copyOfRange(chunk, safe, chunk.length);
            }
            success = true;
        } finally {
            fos.close();
            if (!success) {
                // 上传失败或超限：删除残片，避免留下半截文件
                target.delete();
            }
        }
        return written;
    }

    /** 逐字节读取直到出现 pattern（含 pattern 本身），返回已读字节；超限或 EOF 返回 null。 */
    private static byte[] readUntil(InputStream in, byte[] pattern, int max, long[] consumed)
            throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int matched = 0;
        int b;
        while ((b = in.read()) != -1) {
            consumed[0]++;
            buffer.write(b);
            if (b == (pattern[matched] & 0xFF)) {
                matched++;
                if (matched == pattern.length) {
                    return buffer.toByteArray();
                }
            } else {
                matched = (b == (pattern[0] & 0xFF)) ? 1 : 0;
            }
            if (buffer.size() > max) {
                throw new IOException("请求内容过大");
            }
        }
        return null;
    }

    /** 处理浏览器删除请求：解析 name 参数，删除对应文件并通知电视端同步。 */
    private void handleDelete(OutputStream out, String path) throws IOException {
        String name = null;
        int q = path.indexOf('?');
        if (q >= 0) {
            String query = path.substring(q + 1);
            String[] pairs = query.split("&");
            for (String pair : pairs) {
                if (pair.startsWith("name=")) {
                    try {
                        name = URLDecoder.decode(pair.substring(5), "UTF-8");
                    } catch (Exception ignored) {
                        name = null;
                    }
                    break;
                }
            }
        }
        String safe = safeName(name);
        if (safe.isEmpty()) {
            send(out, 400, "application/json; charset=utf-8", json(false, "文件名无效"));
            return;
        }
        File target = new File(uploadDir, safe);
        boolean deleted = target.isFile() && target.delete();
        Log.i(TAG, "delete " + safe + " -> " + deleted);
        if (deleted) {
            callback.onFilesChanged();
            send(out, 200, "application/json; charset=utf-8", "{\"ok\":true}");
        } else {
            send(out, 404, "application/json; charset=utf-8", json(false, "文件不存在或删除失败"));
        }
    }

    /** 删除上传目录下全部普通文件（保留子目录），并通知电视端同步列表。 */
    private void handleDeleteAll(OutputStream out) throws IOException {
        File[] files = uploadDir.listFiles(new FilenameFilter() {
            @Override
            public boolean accept(File dir, String name) {
                return !new File(dir, name).isDirectory();
            }
        });
        int count = 0;
        if (files != null) {
            for (File file : files) {
                if (file.isFile() && file.delete()) {
                    count++;
                }
            }
        }
        Log.i(TAG, "delete all -> " + count);
        if (count > 0) {
            callback.onFilesChanged();
        }
        send(out, 200, "application/json; charset=utf-8",
                "{\"ok\":true,\"count\":" + count + "}");
    }

    /** 返回上传目录下的文件列表 JSON，按修改时间倒序，与电视端一致。 */
    private String listFilesJson() {
        File[] files = uploadDir.listFiles(new FilenameFilter() {
            @Override
            public boolean accept(File dir, String name) {
                return !new File(dir, name).isDirectory();
            }
        });
        StringBuilder sb = new StringBuilder("{\"ok\":true,\"files\":[");
        if (files != null) {
            Arrays.sort(files, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return Long.compare(b.lastModified(), a.lastModified());
                }
            });
            for (int i = 0; i < files.length; i++) {
                if (i > 0) {
                    sb.append(',');
                }
                File f = files[i];
                sb.append("{\"name\":").append(quote(f.getName()))
                        .append(",\"size\":").append(f.length())
                        .append(",\"time\":").append(f.lastModified())
                        .append('}');
            }
        }
        sb.append("]}");
        return sb.toString();
    }

    /** 统计上传目录下普通文件的总字节数（忽略子目录）。 */
    private static long dirTotalSize(File dir) {
        long total = 0;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile()) {
                    total += file.length();
                }
            }
        }
        return total;
    }

    /** 读掉客户端剩余的请求数据，避免提前关连接导致浏览器报连接重置。 */
    private static void drain(InputStream in, long remaining) throws IOException {
        byte[] buf = new byte[BUFFER_SIZE];
        while (remaining > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, remaining));
            if (n < 0) {
                break;
            }
            remaining -= n;
        }
    }

    private static String readHeaders(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int tail = 0;
        int b;
        while ((b = in.read()) != -1) {
            buffer.write(b);
            tail = ((tail << 8) | b) & 0xFFFFFFFF;
            if (tail == 0x0D0A0D0A) {  // \r\n\r\n
                break;
            }
            if (buffer.size() > MAX_HEADER) {
                throw new IOException("请求头过大");
            }
        }
        return buffer.toString(StandardCharsets.ISO_8859_1.name());
    }

    private static int indexOf(byte[] source, byte[] target, int from) {
        outer:
        for (int i = from; i <= source.length - target.length; i++) {
            for (int j = 0; j < target.length; j++) {
                if (source[i + j] != target[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static String safeName(String raw) {
        if (raw == null) {
            return "";
        }
        String name = raw.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        name = name.replaceAll("[\\x00-\\x1f]", "").trim();
        if (name.equals(".") || name.equals("..")) {
            return "";
        }
        if (name.length() > 120) {
            name = name.substring(name.length() - 120);
        }
        return name;
    }

    private static void send(OutputStream out, int code, String type, String text) throws IOException {
        String reason;
        switch (code) {
            case 200:
                reason = "OK";
                break;
            case 400:
                reason = "Bad Request";
                break;
            case 413:
                reason = "Payload Too Large";
                break;
            case 404:
                reason = "Not Found";
                break;
            case 500:
                reason = "Internal Server Error";
                break;
            default:
                reason = "Error";
                break;
        }
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + " " + reason + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n"
                + "Access-Control-Allow-Origin: *\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private static String json(boolean ok, String message) {
        return "{\"ok\":" + ok + ",\"message\":" + quote(message) + "}";
    }

    private static String quote(String value) {
        String escaped = value == null ? "" : value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
        return "\"" + escaped + "\"";
    }
}
