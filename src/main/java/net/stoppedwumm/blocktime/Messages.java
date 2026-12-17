package net.stoppedwumm.blocktime;

import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static net.stoppedwumm.blocktime.Handset.*;

/** One local inbox per account and server. Only vanilla whisper echoes are recorded. */
final class Messages {
    private static final ExecutorService DISK=Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("Blocktime inbox").factory());
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(ZoneId.systemDefault());
    private record Line(String text, boolean mine, boolean stamp) {}
    private record Chat(String name, long time, boolean mine, String body) {}
    private final Map<String,List<Chat>> chats=new HashMap<>();
    private final List<String> order=new ArrayList<>();
    private final Set<String> unread=new HashSet<>();
    private final List<Line> lines=new ArrayList<>();
    private List<String> contacts=List.of();
    private volatile Path file;
    private Future<List<Chat>> loading;
    private final List<Chat> pending=new ArrayList<>();
    private String peer, notice="";
    private int index,scroll;
    private volatile boolean failed;
    private boolean visible;

    static boolean valid(String name) { return name.matches("[a-zA-Z0-9_]{1,16}"); }
    static String key(String name) { return name.toLowerCase(Locale.ROOT); }

    void connect(Path dir, UUID account, String server) {
        Path next=dir.resolve("blocktime-messages").resolve(account.toString())
            .resolve(UUID.nameUUIDFromBytes(server.getBytes(UTF_8))+".tsv");
        if (next.equals(file)) return;
        file=next;
        chats.clear(); order.clear(); unread.clear(); pending.clear(); lines.clear();
        failed=false;
        peer=null;
        index=scroll=0;
        loading=DISK.submit(()->{
            List<Chat> history=new ArrayList<>();
            if (Files.exists(next)) try (var rows=Files.lines(next,UTF_8)) {
                rows.forEach(row->{
                    String[] f=row.split("\t",4);
                    if (f.length!=4 || !valid(f[2])) return;
                    try { history.add(new Chat(f[2],Long.parseLong(f[0]),f[1].equals("out"),f[3])); }
                    catch (NumberFormatException ignored) {}
                });
            }
            return history;
        });
    }

    private void ready() {
        if (loading==null || !loading.isDone()) return;
        try { for (Chat c:loading.get()) add(c); }
        catch (Exception e) { failed=true; }
        loading=null;
        pending.forEach(this::add);
        pending.clear();
        if (peer!=null) rebuild();
    }

    static String whisperCommand(String target,String value) {
        String body=value.strip();
        if (!valid(target) || body.isEmpty() || body.length()>230 ||
            value.codePoints().anyMatch(Character::isISOControl)) return null;
        return "msg "+target+" "+body;
    }

    private void add(Chat c) {
        String id=key(c.name);
        chats.computeIfAbsent(id,k->new ArrayList<>()).add(c);
        order.remove(id);
        order.addFirst(id);
    }

    void receive(String name,boolean mine,String text) {
        if (file==null || !valid(name)) return;
        ready();
        Chat c=new Chat(name,System.currentTimeMillis(),mine,text.replaceAll("[\\p{Cntrl}]+"," "));
        // Preserve the selected recipient if a different conversation moves to the top.
        String selected=visible && peer==null && index>0 ? names().get(index-1) : null;
        if (loading==null) add(c); else pending.add(c);
        if (selected!=null) {
            var refreshed=names();
            for (int i=0;i<refreshed.size();i++) if (refreshed.get(i).equalsIgnoreCase(selected)) index=i+1;
        }
        if (visible && name.equalsIgnoreCase(peer)) {
            notice="";
            if (loading==null) append(c);
        } else if (!mine) unread.add(key(name));
        Path target=file;
        DISK.execute(()->{
            try {
                Files.createDirectories(target.getParent());
                Files.writeString(target,c.time+"\t"+(mine?"out":"in")+"\t"+name+"\t"+c.body+"\n",
                    UTF_8,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
            } catch (IOException e) { if (target.equals(file)) failed=true; }
        });
    }

    void open(List<String> roster,String self) {
        ready();
        visible=true;
        peer=null;
        index=0;
        notice="";
        contacts=roster.stream().filter(Messages::valid).filter(n->!n.equalsIgnoreCase(self)).sorted().toList();
    }

    void hide() { visible=false; }
    int unread() { return unread.size(); }
    private List<String> names() {
        Map<String,String> names=new LinkedHashMap<>();
        for (String id:order) names.put(id,chats.get(id).getLast().name);
        for (String name:contacts) names.putIfAbsent(key(name),name);
        return new ArrayList<>(names.values());
    }

    private void append(Chat c) {
        int before=lines.size();
        lines.add(new Line((c.mine?"You ":"In ")+CLOCK.format(Instant.ofEpochMilli(c.time)),c.mine,true));
        for (int i=0;i<c.body.length();) {
            int end=c.body.offsetByCodePoints(i,Math.min(16,c.body.codePointCount(i,c.body.length())));
            lines.add(new Line(c.body.substring(i,end),c.mine,false));
            i=end;
        }
        if (scroll>0) scroll+=lines.size()-before;
    }

    private void rebuild() {
        scroll=0;
        lines.clear();
        for (Chat c:chats.getOrDefault(key(peer),List.of())) append(c);
    }

    private void select(String name) {
        name=name.strip();
        if (!valid(name)) { notice="Invalid name"; return; }
        peer=name;
        unread.remove(key(name));
        notice="";
        rebuild();
    }

    boolean press(int k,Consumer<String> command) {
        ready();
        if (peer==null) {
            if (k==3) return true;
            if (loading!=null) return false;
            var list=names();
            if (k<=2) index=Math.floorMod(index+(k==1?-1:1),list.size()+1);
            else if (index==0) PhoneTextBox.edit("Player name","",16,this::select);
            else select(list.get(index-1));
        } else if (k==3) { peer=null; notice=""; index=0; }
        else if (k<=2) scroll=Math.clamp(scroll+(k==1?1:-1),0,Math.max(0,lines.size()-11));
        else {
            String target=peer;
            PhoneTextBox.edit("To "+target,"",230,value->{
                String whisper=whisperCommand(target,value);
                if (whisper==null) { notice="Invalid message"; return; }
                notice="Awaiting echo";
                command.accept(whisper);
            });
        }
        return false;
    }

    void draw(Handset h,Link link,String confirm) {
        ready();
        h.frame(peer==null?"Messages":peer,link);
        if (peer==null) {
            var list=names();
            String[] rows=new String[list.size()+1];
            rows[0]="+ New message";
            for(int i=0;i<list.size();i++) rows[i+1]=(unread.contains(key(list.get(i)))?"* ":"")+list.get(i);
            if (loading!=null) h.label("Loading...",61,110,WHITE);
            else h.list(rows,index,52);
        } else {
            h.box(7,46,108,136,9,0xff121217);
            int end=lines.size()-scroll, start=Math.max(0,end-11);
            if (end==0) h.small("No messages yet",61,108,WHITE);
            for (int i=start;i<end;i++) {
                Line line=lines.get(i);
                int y=176-12*(end-i), x=line.mine?65:57;
                if (!line.stamp) h.box(x-47,y-2,94,12,4,line.mine?0xff226ada:0xff3d4153);
                h.small(line.text,x,y,line.stamp?0xffc7cfdf:WHITE);
            }
        }
        h.small(failed?"Storage error":!notice.isEmpty()?notice:peer==null?"Local whispers":"Up / down: scroll",61,192,WHITE);
        h.finish("< Back "+confirm+(peer==null?" Open":" Write"));
    }
}
