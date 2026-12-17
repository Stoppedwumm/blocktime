package net.stoppedwumm.blocktime;

import com.google.gson.Gson;
import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Private to one Minecraft session. Only the local browser companion posts here. */
final class MediaBridge {
    record Result(String id, String title) {}
    record Track(String query, boolean picture, boolean sharing, String title, String artist, int elapsed, int duration, int volume, boolean playing, List<Result> results) {}
    record Command(String action, String value) {}
    record Reply(boolean visible, Command command) {}
    static final class Channel {
        volatile Track track;
        volatile long seen;
        volatile int[] pixels;
        final ArrayBlockingQueue<Command> commands=new ArrayBlockingQueue<>(12);
        boolean online() { return track!=null && System.nanoTime()-seen<4_000_000_000L; }
    }

    private static final Gson JSON=new Gson();
    private HttpServer server;
    private volatile String code;
    private long retry;
    private static final SecureRandom RANDOM=new SecureRandom();
    private volatile String token, request, acknowledged;
    private Path keyFile;
    private long launchAt;
    private record Demand(String kind, String request) {}

    private void newCode() {
        code=Integer.toString(10000000+RANDOM.nextInt(90000000));
    }

    boolean paired() { return token!=null; }

    private synchronized String pair(String pin) throws IOException {
        if (active==null || code==null || !code.equals(pin)) return null;
        byte[] key=new byte[32];
        RANDOM.nextBytes(key);
        String next=HexFormat.of().formatHex(key);
        Files.createDirectories(keyFile.getParent());
        Path tmp=Files.createTempFile(keyFile.getParent(),"media-", ".tmp");
        try {
            if (Files.getFileStore(tmp).supportsFileAttributeView("posix"))
                Files.setPosixFilePermissions(tmp,PosixFilePermissions.fromString("rw-------"));
            Files.writeString(tmp,next,UTF_8);
            Files.move(tmp,keyFile,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
        token=next;
        newCode();
        return next;
    }

    synchronized void forget() {
        try { Files.deleteIfExists(keyFile); }
        catch (IOException e) { return; }
        token=null;
        newCode();
        clearChannels();
    }

    boolean shouldLaunch() {
        if (!paired() || active==null || launchAt==0 || System.nanoTime()<launchAt) return false;
        launchAt=0;
        return !Objects.equals(request,acknowledged) && !active.online();
    }
    private volatile Channel active;
    final Channel video=new Channel(), music=new Channel();

    String code() { return code; }
    void show(Channel channel,Path config) {
        request=UUID.randomUUID().toString();
        launchAt=System.nanoTime()+5_000_000_000L;
        active=channel;
        if (server!=null) return;
        try {
            keyFile=config.resolve("blocktime-media.key");
            token=null;
            if (Files.isRegularFile(keyFile,LinkOption.NOFOLLOW_LINKS) && Files.size(keyFile)==64) {
                String saved=Files.readString(keyFile,UTF_8);
                if (saved.matches("[0-9a-f]{64}")) token=saved;
            }
            var local=HttpServer.create(new InetSocketAddress("127.0.0.1",38761),8);
            newCode();
            local.createContext("/",this::handle);
            local.start();
            server=local;
        } catch (IOException | RuntimeException e) { code=null; token=null; }
    }

    void hide() {
        active=null;
        video.pixels=null;
    }

    void close() {
        if (server==null) return;
        hide();
        code=null;
        server.stop(0);
        server=null;
        token=null;
        clearChannels();
    }

    private void clearChannels() {
        video.pixels=null;
        for (Channel c:List.of(video,music)) {
            c.track=null;
            c.commands.clear();
        }
    }

    private void handle(HttpExchange x) throws IOException {
        try (x) {
            var headers=x.getRequestHeaders();
            String origin=headers.getFirst("Origin");
            if (!x.getRequestMethod().equals("POST") || !"127.0.0.1:38761".equals(headers.getFirst("Host"))
                || origin==null || !origin.matches("chrome-extension://[a-p]{32}")) {
                x.sendResponseHeaders(403,-1);
                return;
            }
            String path=x.getRequestURI().getPath();
            String supplied=headers.getFirst("X-Blocktime");
            if (path.equals("/pair")) {
                if (System.nanoTime()<retry) { x.sendResponseHeaders(429,-1); return; }
                String saved=pair(supplied);
                if (saved==null) {
                    retry=System.nanoTime()+1_000_000_000L;
                    x.sendResponseHeaders(403,-1);
                } else respond(x,saved);
                return;
            }
            String saved=token;
            if (path.equals("/identity")) {
                respond(x,saved==null ? "" : saved.substring(0,16));
                return;
            }
            if (saved==null || !saved.equals(supplied)) { x.sendResponseHeaders(403,-1); return; }
            if (path.equals("/forget")) {
                forget();
                x.sendResponseHeaders(token==null ? 204 : 500,-1);
                return;
            }
            if (path.equals("/demand")) {
                Channel current=active;
                String id=request;
                if (current!=null) acknowledged=id;
                respond(x,new Demand(current==null ? "" : current==music ? "music" : "video",id));
                return;
            }
            if (!Set.of("/video","/music","/frame").contains(path)) { x.sendResponseHeaders(404,-1); return; }
            byte[] data=x.getRequestBody().readNBytes(32769);
            if (data.length>32768) { x.sendResponseHeaders(413,-1); return; }
            if (path.equals("/frame")) {
                if (data.length!=108*61*4) { x.sendResponseHeaders(400,-1); return; }
                if (active==video) {
                    int[] rgb=new int[108*61];
                    for (int i=0;i<rgb.length;i++) {
                        int j=i*4;
                        rgb[i]=0xff000000|(data[j]&255)<<16|(data[j+1]&255)<<8|(data[j+2]&255);
                    }
                    video.pixels=rgb;
                }
                x.sendResponseHeaders(204,-1);
                return;
            }
            Channel c=path.equals("/video") ? video : music;
            Track t=JSON.fromJson(new String(data,UTF_8),Track.class);
            if (t==null || t.query==null || t.title==null || t.artist==null || t.results==null || t.results.size()>20 ||
                t.results.stream().anyMatch(r -> r==null || r.title==null || r.id==null || !r.id.matches("[a-zA-Z0-9_-]{11}"))) {
                x.sendResponseHeaders(400,-1);
                return;
            }
            if (!c.online()) c.commands.clear();
            if (!t.picture) c.pixels=null;
            c.track=t;
            c.seen=System.nanoTime();
            respond(x,new Reply(active==c,c.commands.poll()));
        } catch (RuntimeException badInput) {
            // The exchange closes without changing the last valid frame.
        }
    }

    private static void respond(HttpExchange x,Object value) throws IOException {
        byte[] reply=JSON.toJson(value).getBytes(UTF_8);
        x.getResponseHeaders().set("Cache-Control","no-store");
        x.getResponseHeaders().set("Content-Type","application/json");
        x.sendResponseHeaders(200,reply.length);
        x.getResponseBody().write(reply);
    }
}
