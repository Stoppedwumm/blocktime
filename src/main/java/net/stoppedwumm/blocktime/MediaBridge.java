package net.stoppedwumm.blocktime;

import com.google.gson.Gson;
import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Private to one Minecraft session. Only the local browser companion posts here. */
final class MediaBridge {
    record Result(String id, String title) {}
    record Track(String query, boolean picture, String title, String artist, int elapsed, int duration, int volume, boolean playing, List<Result> results) {}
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
    private volatile Channel active;
    final Channel video=new Channel(), music=new Channel();

    String code() { return code; }
    void show(Channel channel) {
        active=channel;
        if (server!=null) return;
        try {
            var local=HttpServer.create(new InetSocketAddress("127.0.0.1",38761),8);
            code=Integer.toString(10000000+new SecureRandom().nextInt(90000000));
            local.createContext("/",this::handle);
            local.start();
            server=local;
        } catch (IOException | RuntimeException e) { code=null; }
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
            if (code==null || !code.equals(headers.getFirst("X-Blocktime"))) {
                retry=System.nanoTime()+500_000_000L;
                x.sendResponseHeaders(403,-1);
                return;
            }
            if (System.nanoTime()<retry) { x.sendResponseHeaders(429,-1); return; }
            String path=x.getRequestURI().getPath();
            if (path.equals("/pair")) { x.sendResponseHeaders(204,-1); return; }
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
            byte[] reply=JSON.toJson(new Reply(active==c,c.commands.poll())).getBytes(UTF_8);
            x.getResponseHeaders().set("Content-Type","application/json");
            x.sendResponseHeaders(200,reply.length);
            x.getResponseBody().write(reply);
        } catch (RuntimeException badInput) {
            // The exchange closes without changing the last valid frame.
        }
    }
}
