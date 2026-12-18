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
    private volatile BlockingQueue<byte[]> playback = new ArrayBlockingQueue<>(5);
    private volatile WebSocket socket;
    volatile String[] state = {"offline", "", "", ""};
    volatile Contacts.Book book;
    volatile String[] mix = {"mix","","",""};
    volatile int mic = 100, playbackGain = 100;
    private Path config;
    boolean sameServer;
    String currentAddress="";
    static final String DEFAULT_URL = "wss://blovoip.stoppedwumm.net/ws";

    static Properties load(Path file) throws IOException {
        var props = new Properties();
        if (Files.exists(file)) try (Reader r = Files.newBufferedReader(file)) { props.load(r); }
        return props;
    }

    static void save(Path file, Properties props) throws IOException {
        Path tmp = Files.createTempFile(file.toAbsolutePath().getParent(),"blocktime-", ".tmp");
        try {
            try (Writer w = Files.newBufferedWriter(tmp)) { props.store(w,"Blocktime"); }
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }

    static int gain(Properties props, String key) {
        try { return Math.clamp(Integer.parseInt(props.getProperty(key,"100")),0,200); }
        catch (NumberFormatException e) { return 100; }
    }

    void volume(boolean input, int value) {
        try {
            var props = load(config);
            props.setProperty(input ? "mic" : "playback",Integer.toString(value));
            save(config,props);
            if (input) mic=value; else playbackGain=value;
        } catch (IOException e) { notice="Save failed"; }
    }

    static void amplify(byte[] pcm, int percent) {
        if (percent == 100) return;
        for (int i=0;i<pcm.length;i+=2) {
            int sample = (pcm[i]&255) | (pcm[i+1]<<8);
            int adjusted = Math.clamp(sample*percent/100, -32768,32767);
            pcm[i]=(byte)adjusted;
            pcm[i+1]=(byte)(adjusted>>8);
        }
    }

    static String serverKey(String address) {
        if (address == null || address.isBlank()) return "";
        String host = address.trim().toLowerCase(Locale.ROOT).replaceFirst(":25565$", "");
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(host.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
    volatile String notice = "";
    volatile boolean muted, closed;
    private volatile int generation;
    private SourceDataLine output;
    private TargetDataLine input;
    final Microphones microphones=new Microphones();
    volatile String micId="";
    private volatile int captureId;
    private boolean capturing;
    private volatile int peak;
    private volatile long lastFrame;

    volatile boolean inputFailed, outputFailed;

    private String consent = "";
    volatile boolean callsV2, friendsOnly;
    volatile String callId="", picture="";
    private String cardName="", dialed="";
    private boolean ringing, accepted;

    synchronized void publish(String portrait) {
        if (callsV2 && !closed && socket!=null) send("avatar "+portrait,null);
    }

    static URI endpoint(String value) {
        URI uri = URI.create(value.trim().replaceFirst("(?i)^https://", "wss://"));
        if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null)
            throw new IllegalArgumentException("Invalid relay URL");
        if (!"wss".equals(uri.getScheme()) && !("ws".equals(uri.getScheme())
                && List.of("localhost","127.0.0.1","[::1]").contains(uri.getHost())))
            throw new IllegalArgumentException("Remote nodes require WSS");
        if (uri.getRawPath().isEmpty() || uri.getRawPath().equals("/")) {
            String query = uri.getRawQuery();
            return uri.resolve("/ws" + (query == null ? "" : "?" + query));
        }
        return uri;
    }

    void connect(Path file, String name) { connect(file,name,""); }

    void connect(Path file, String name, String address) {
        config = file;
        currentAddress=address == null ? "" : address;
        try {
            if (Files.notExists(file)) Files.writeString(file,
                "url=" + DEFAULT_URL + "\ntoken=\n", StandardOpenOption.CREATE_NEW);
            Properties props = load(file);
            micId = props.getProperty("micDevice","");
            mic = gain(props,"mic");
            playbackGain = gain(props,"playback");
            String token = props.getProperty("token", "").trim();
            String url = props.getProperty("url", "").trim();
            if (url.isEmpty() && !token.isEmpty()) throw new IllegalArgumentException("Token requires a relay URL");
            URI uri = endpoint(url.isEmpty() ? DEFAULT_URL : url);
            String server = serverKey(address);
            sameServer = !server.isEmpty();
            Path directory = Files.createDirectories(file.resolveSibling("blocktime-keys"));
            String profile = UUID.nameUUIDFromBytes((uri + "/" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            Path key = directory.resolve(profile);
            if (Files.notExists(key)) {
                byte[] secret = new byte[32];
                new java.security.SecureRandom().nextBytes(secret);
                Files.writeString(key, HexFormat.of().formatHex(secret), StandardOpenOption.CREATE_NEW);
            }
            var builder = HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8))
                .header("X-Blocktime-Calls","2").header("X-Blocktime-Rooms","1").header("X-Player", name).header("X-Blocktime-Key", Files.readString(key).trim());
            if (sameServer) builder.header("X-Blocktime-Server",server);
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
        else if (cmd.startsWith("dial ") || cmd.startsWith("call ")) {
            if (!callsV2) { notice="Update relay"; return; }
            if (!state[0].equals("idle")) return;
            dialed=cmd.substring(cmd.lastIndexOf(' ')+1);
            consent="";
        } else if (cmd.equals("accept") || cmd.equals("decline")) {
            if (callId.isEmpty() || !state[0].equals("incoming") || !ringing ||
                    !state[1].equals(cardName)) return;
            if (cmd.equals("accept")) consent="direct|"+cardName+"|"+callId;
            cmd+=" "+callId;
        }
        else if (cmd.startsWith("join ") || cmd.startsWith("create ")) {
            String[] parts=cmd.split(" ",3);
            consent = "room|" + parts[parts.length-1];
        }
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
            if (next.length==3 && next[0].equals("calls") && next[1].equals("2")) {
                friendsOnly=next[2].equals("friends");
                callsV2=true;
            } else if (callsV2 && next.length==1 && next[0].equals("ringringmf")) {
                ringing=true;
            } else if (callsV2 && next.length==4 && next[0].equals("card")) {
                if (!next[1].matches("[0-9a-f]{24}") || !Messages.valid(next[2])) { close(); return null; }
                callId=next[1];
                cardName=next[2];
                picture=Portrait.valid(next[3]) ? next[3] : "";
                accepted=false;
            } else if (next.length==3 && next[0].equals("reply") && callId.equals(next[1])) {
                accepted=next[2].equals("accepted") && state[0].equals("outgoing")
                    && state[1].equals(cardName) && dialed.equalsIgnoreCase(cardName);
                if (!next[2].equals("accepted")) notice=next[2];
            } else if (next.length == 5 && next[0].equals("social")) book = Contacts.Book.parse(next);
            else if (next.length == 2 && next[0].equals("notice")) notice = next[1];
            else if (next.length == 4 && "mix".equals(next[0])) mix=next;
            else if ("error".equals(next[0])) { notice = next.length>1 ? next[1] : "Unavailable"; if (state[0].equals("idle")) dialed=""; }
            else if (next.length == 4) {
                if (next[0].equals("incoming") && (!callsV2 || !ringing || !next[1].equals(cardName))) {
                    send("leave",null);
                    notice="Update relay";
                    ws.request(1);
                    return null;
                }
                boolean changed = !next[0].equals(state[0]) || !next[1].equals(state[1]);
                if (changed && (next[0].equals("direct") || next[0].equals("room"))) {
                    boolean direct=next[0].equals("direct");
                    String required=next[0]+"|"+next[1]+(direct ? "|"+callId : "");
                    if (!consent.equals(required) || (direct && !(state[0].equals("waiting") ||
                            state[0].equals("confirming")))) { close(); return null; }
                    consent = "";
                    muted = false;
                    var queue=new ArrayBlockingQueue<byte[]>(5);
                    playback=queue;
                    int session = ++generation;
                    inputFailed=outputFailed=false;
                    Thread.ofPlatform().daemon().name("Blocktime playback").start(() -> play(session,queue));
                    startCapture();
                } else if (changed && next[0].equals("idle")) stop();
                if (changed && next[0].equals("confirming")) {
                    // Acknowledge only our still-pending attempt, once per call.
                    if (!accepted || !state[0].equals("outgoing") || !next[1].equals(cardName)
                            || callId.isEmpty() || !dialed.equalsIgnoreCase(cardName)) {
                        send("leave",null);
                        ws.request(1);
                        return null;
                    }
                    accepted=false;
                    dialed="";
                    consent="direct|"+cardName+"|"+callId;
                    send("confirm "+callId,null);
                }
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

    // Keep device I/O independent. Some drivers only report available bytes after
    // the first blocking read or write, and mic permission can take several seconds.
    private static final AudioFormat PCM = new AudioFormat(16000,16,1,true,false);

    private void play(int session, BlockingQueue<byte[]> queue) {
        try (SourceDataLine out=AudioSystem.getSourceDataLine(PCM)) {
            out.open(PCM,3200);
            synchronized (this) {
                if (session!=generation) return;
                output=out;
            }
            out.start();
            while (session==generation) {
                byte[] frame=queue.poll(50,TimeUnit.MILLISECONDS);
                if (frame==null || session!=generation) continue;
                amplify(frame,playbackGain);
                out.write(frame,0,frame.length);
            }
        } catch (Exception ex) {
            synchronized (this) {
                if (session==generation) outputFailed=true;
            }
        }
    }

    synchronized void chooseMic(String id) {
        if (config==null) { notice="No config"; return; }
        try {
            var props=load(config);
            props.setProperty("micDevice",id);
            save(config,props);
        } catch (IOException e) { notice="Save failed"; return; }
        micId=id;
        if (capturing) startCapture();
        else notice="Mic saved";
    }

    private void startCapture() {
        capturing=true;
        int id=++captureId;
        String device=micId;
        TargetDataLine old=input;
        input=null;
        inputFailed=false;
        lastFrame=0;
        peak=0;
        Thread.ofPlatform().daemon().name("Blocktime capture").start(() -> {
            if (old!=null) old.close();
            if (id==captureId) capture(id,device);
        });
    }

    int micLevel() {
        if (muted || inputFailed || System.nanoTime()-lastFrame>300_000_000L) return 0;
        return (int)(100*Math.sqrt(peak/32768.0));
    }

    private void capture(int id,String device) {
        try (TargetDataLine in=Microphones.open(device)) {
            AudioFormat format=in.getFormat();
            int size=(int)format.getSampleRate()/50*format.getFrameSize();
            synchronized (this) {
                if (id!=captureId) return;
                input=in;
            }
            in.start();
            while (id==captureId) {
                byte[] raw=new byte[size];
                for(int pos=0;pos<size;) {
                    int n=in.read(raw,pos,size-pos);
                    if (id!=captureId) return;
                    if (n<=0) throw new IOException("Microphone stopped");
                    pos+=n;
                }
                if (muted) continue;
                byte[] frame=Microphones.mono(raw,format.getChannels());
                amplify(frame,mic);
                int max=0;
                for (int i=0;i<640;i+=2)
                    max=Math.max(max,Math.abs((frame[i]&255)|(frame[i+1]<<8)));
                synchronized (this) {
                    if (id==captureId && !muted) {
                        peak=Math.max(max,peak*4/5);
                        lastFrame=System.nanoTime();
                        send(null,frame);
                    }
                }
            }
        } catch (Exception ex) {
            synchronized (this) {
                if (id==captureId) inputFailed=true;
            }
        }
    }

    private void stop() {
        mix = new String[]{"mix","","",""};
        generation++;
        captureId++;
        capturing=false;
        peak=0;
        // Closing the lines unblocks a pending read/write without blocking the game.
        if (input!=null) Thread.startVirtualThread(input::close);
        if (output!=null) Thread.startVirtualThread(output::close);
        input=null;
        output=null;
        inputFailed=outputFailed=false;
        consent=dialed=callId=cardName=picture="";
        ringing=accepted=false;
        playback.clear();
    }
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
