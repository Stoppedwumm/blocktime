package net.stoppedwumm.blocktime;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import javax.sound.sampled.*;

final class Link implements WebSocket.Listener {
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private final StringBuilder text = new StringBuilder();
    private final ByteBuffer packet = ByteBuffer.allocate(640);
    private final BlockingQueue<byte[]> playback = new ArrayBlockingQueue<>(5);
    private volatile WebSocket socket;
    volatile String[] state = {"offline", "", "", ""};
    volatile Contacts.Book book;
    volatile String notice = "";
    volatile boolean muted, closed;
    private volatile int generation;
    private String consent = "";

    static URI endpoint(String value) {
        URI uri = URI.create(value.trim());
        if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null)
            throw new IllegalArgumentException("Invalid relay URL");
        if (uri.getRawPath().isEmpty() || uri.getRawPath().equals("/")) {
            String query = uri.getRawQuery();
            return uri.resolve("/ws" + (query == null ? "" : "?" + query));
        }
        return uri;
    }

    void connect(Path file, String name) {
        try {
            if (Files.notExists(file)) Files.writeString(file,
                "url=ws://127.0.0.1:8080/ws\ntoken=\n", StandardOpenOption.CREATE_NEW);
            Properties props = new Properties();
            try (Reader r = Files.newBufferedReader(file)) { props.load(r); }
            String token = props.getProperty("token", "").trim();
            URI uri = endpoint(props.getProperty("url"));
            if (!"wss".equals(uri.getScheme()) && !("ws".equals(uri.getScheme())
                    && List.of("localhost","127.0.0.1","[::1]").contains(uri.getHost())))
                throw new IllegalArgumentException();
            Path directory = Files.createDirectories(file.resolveSibling("blocktime-keys"));
            String profile = UUID.nameUUIDFromBytes((uri + "/" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            Path key = directory.resolve(profile);
            if (Files.notExists(key)) {
                byte[] secret = new byte[32];
                new java.security.SecureRandom().nextBytes(secret);
                Files.writeString(key, HexFormat.of().formatHex(secret), StandardOpenOption.CREATE_NEW);
            }
            var builder = HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8))
                .header("X-Player", name).header("X-Blocktime-Key", Files.readString(key).trim());
            if (!token.isEmpty()) builder.header("Authorization", "Bearer " + token);
            builder.buildAsync(uri, this).exceptionally(e -> {
                close();
                Throwable cause = e instanceof CompletionException ? e.getCause() : e;
                if (cause instanceof WebSocketHandshakeException handshake) {
                    int status = handshake.getResponse().statusCode();
                    notice = switch (status) {
                        case 401 -> token.isEmpty() ? "Set token" : "Check token";
                        case 404 -> "Check URL (404)";
                        case 409 -> "Already online";
                        default -> "HTTP " + status;
                    };
                } else if (cause instanceof javax.net.ssl.SSLException) notice = "TLS error";
                else if (cause instanceof HttpTimeoutException) notice = "Timed out";
                else notice = "Cannot connect";
                return null;
            });
        } catch (Exception e) { close(); notice = "Check config"; }
    }

    @Override public synchronized void onOpen(WebSocket ws) {
        if (closed) { ws.abort(); return; }
        socket = ws;
        ws.request(1);
    }

    synchronized void command(String cmd) {
        if (closed || socket == null) return;
        notice = "";
        if (cmd.equals("leave")) stop();
        else if (cmd.startsWith("dial ")) consent = "direct|" + cmd.substring(cmd.lastIndexOf(' ') + 1);
        else if (cmd.startsWith("call ") || cmd.startsWith("accept "))
            consent = "direct|" + cmd.substring(cmd.indexOf(' ') + 1);
        else if (cmd.startsWith("join ")) consent = "room|" + cmd.substring(5);
        send(cmd, null);
    }

    private CompletableFuture<WebSocket> pending = CompletableFuture.completedFuture(null);

    private synchronized void send(String msg, byte[] audio) {
        if (closed || socket == null || (audio != null && !pending.isDone())) return;
        pending = pending.thenCompose(ignored -> msg != null ? socket.sendText(msg, true)
            : socket.sendBinary(ByteBuffer.wrap(audio), true));
        pending.exceptionally(e -> { close(); return null; });
    }

    @Override public synchronized CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
        if (closed) return null;
        text.append(data);
        if (text.length() > 32768) { close(); return null; }
        if (last) {
            String[] next = text.toString().split("\\|", -1);
            text.setLength(0);
            if (next.length == 5 && next[0].equals("social")) book = Contacts.Book.parse(next);
            else if (next.length == 2 && next[0].equals("notice")) notice = next[1];
            else if ("error".equals(next[0])) { notice = "Unavailable"; consent = ""; }
            else if (next.length == 4) {
                boolean changed = !next[0].equals(state[0]) || !next[1].equals(state[1]);
                if (changed && (next[0].equals("direct") || next[0].equals("room"))) {
                    if (!consent.equals(next[0] + "|" + next[1])) { close(); return null; }
                    consent = "";
                    muted = false;
                    playback.clear();
                    int session = ++generation;
                    Thread.startVirtualThread(() -> sound(session));
                } else if (changed && next[0].equals("idle")) stop();
                state = next;
            }
        }
        ws.request(1);
        return null;
    }

    @Override public CompletionStage<?> onBinary(WebSocket ws, ByteBuffer bytes, boolean last) {
        packet.put(bytes);
        if (last) {
            if (!packet.hasRemaining()) playback.offer(packet.array().clone());
            packet.clear();
        }
        ws.request(1);
        return null;
    }

    private void sound(int session) {
        AudioFormat format = new AudioFormat(16000, 16, 1, true, false);
        try (SourceDataLine out = AudioSystem.getSourceDataLine(format);
             TargetDataLine in = AudioSystem.getTargetDataLine(format)) {
            out.open(format, 3200);
            in.open(format, 3200);
            if (session != generation) return;
            out.start();
            in.start();
            while (session == generation) {
                if (in.available() >= 640) {
                    byte[] frame = new byte[640];
                    if (in.read(frame, 0, 640) == 640) synchronized (this) {
                        if (session == generation && !muted) send(null, frame);
                    }
                }
                if (out.available() >= 640) {
                    byte[] frame = playback.poll();
                    if (frame != null) out.write(frame, 0, 640);
                }
                Thread.sleep(2);
            }
        } catch (Exception ex) {
            synchronized (this) {
                if (session == generation) {
                    command("leave");
                    notice = "Audio error";
                }
            }
        }
    }

    private void stop() { generation++; consent = ""; playback.clear(); }
    synchronized void close() {
        closed = true;
        book = null;
        stop();
        state = new String[]{"offline", "", "", ""};
        if (socket != null) socket.abort();
    }
    @Override public void onError(WebSocket ws, Throwable e) { close(); }
    @Override public CompletionStage<?> onClose(WebSocket ws, int status, String reason) {
        close();
        notice = status == 1008 ? "Already online" : "Disconnected";
        return null;
    }
}
