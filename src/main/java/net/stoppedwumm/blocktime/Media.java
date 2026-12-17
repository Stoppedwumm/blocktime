package net.stoppedwumm.blocktime;

import java.util.*;
import static net.stoppedwumm.blocktime.Handset.*;

final class Media {
    private static final String[] KEYS="A B C D E F G H I J K L M N O P Q R S T U V W X Y Z 0 1 2 3 4 5 6 7 8 9 _ DEL Go Back".split(" ");
    private static final String[] ACTIONS={"toggle","next","prev","forward","rewind","louder","quieter","search","results"};
    private static final String[] LABELS={"Play","Next","Previous","+10 sec","-10 sec","Volume +","Volume -","Search","Results"};
    private static final int RED=0xffff264e;
    private enum Mode { PLAYER, SEARCH, RESULTS }
    private final MediaBridge bridge=new MediaBridge();
    private MediaBridge.Channel channel;
    private Mode mode;
    private int selected, cursor, pick;
    private String query="";
    private List<MediaBridge.Result> matches=List.of();
    private boolean waiting;

    void open(boolean music,java.nio.file.Path config) {
        channel=music ? bridge.music : bridge.video;
        mode=Mode.PLAYER;
        selected=0;
        bridge.show(channel,config);
    }
    void tick(java.util.function.Consumer<java.net.URI> launch) {
        if (bridge.shouldLaunch()) {
            var uri=java.net.URI.create(channel==bridge.music ? "https://music.youtube.com/" : "https://www.youtube.com/");
            Thread.startVirtualThread(() -> launch.accept(uri));
        }
    }
    void hide() { bridge.hide(); }
    void close() { bridge.close(); }
    private void send(String action,String value) {
        channel.commands.offer(new MediaBridge.Command(action,value));
    }
    boolean press(int key) {
        if (!channel.online()) {
            if (key==4 && bridge.paired()) bridge.forget();
            return key==3;
        }
        if (mode==Mode.SEARCH) {
            if (key!=5) {
                cursor=Math.floorMod(cursor+switch(key) {case 1 -> -5; case 2 -> 5; case 3 -> -1; default -> 1;},40);
            } else if (cursor==39) mode=Mode.PLAYER;
            else if (cursor==38) {
                if (!query.isBlank()) {
                    send("search",query);
                    matches=List.of();
                    waiting=true;
                    pick=0;
                    mode=Mode.RESULTS;
                }
            } else if (cursor==37) query=query.substring(0,Math.max(0,query.length()-1));
            else if (query.length()<60) query+=cursor==36 ? " " : KEYS[cursor];
            return false;
        }
        if (mode==Mode.RESULTS) {
            if (key==3) mode=Mode.PLAYER;
            else if (!matches.isEmpty()) {
                if (key>=4) {
                    send("watch",matches.get(pick).id());
                    mode=Mode.PLAYER;
                    selected=0;
                } else pick=Math.floorMod(pick+(key==1 ? -1 : 1),matches.size());
            }
            return false;
        }
        if (key==3) return true;
        if (key==1 || key==2) selected=Math.floorMod(selected+(key==1 ? -1 : 1),ACTIONS.length);
        else if (selected==7) { mode=Mode.SEARCH; cursor=0; query=""; }
        else if (selected==8) { mode=Mode.RESULTS; pick=0; waiting=false; matches=channel.track.results(); }
        else send(ACTIONS[selected],"");
        return false;
    }

    private static String time(int seconds) { return "%d:%02d".formatted(seconds/60,seconds%60); }
    private static String window(String s) {
        if (s.length()<=17) return s;
        String loop=s+"   "+s;
        int offset=(int)((System.currentTimeMillis()/350)%(s.length()+3));
        return loop.substring(offset,offset+17);
    }

    void draw(Handset h,Link link,String confirm) {
        boolean music=channel==bridge.music;
        h.frame(music ? "YT Music" : "YouTube",link);
        h.box(6,46,110,164,9,0xff121217);
        var t=channel.track;
        if (t==null || !channel.online()) {
            h.label("Blocktime",61,69,WHITE);
            h.label("Media Link",61,82,RED);
            if (bridge.code()==null) h.small("Port 38761 busy",61,122,WHITE);
            else {
                h.small(music ? "music.youtube.com" : "www.youtube.com",61,108,WHITE);
                h.small(bridge.paired() ? "Reconnecting..." : "Pair in extension",61,124,WHITE);
                h.label(bridge.code(),61,145,WHITE);
                if (bridge.paired()) h.small("Right: unpair",61,170,ORANGE);
            }
            h.finish("< Home");
        } else if (mode==Mode.SEARCH) {
            h.small(query.isEmpty() ? "Search" : query.substring(Math.max(0,query.length()-17)),61,54,WHITE);
            for (int i=0;i<40;i++) {
                int x=11+i%5*20,y=67+i/5*17;
                h.box(x,y,19,15,4,i==cursor ? RED : 0xff31313c);
                h.small(KEYS[i],x+9,y+5,WHITE);
            }
            h.finish("Go: search");
        } else if (mode==Mode.RESULTS) {
            if (waiting && query.equalsIgnoreCase(t.query()) && t.results().size()>matches.size())
                matches=t.results();
            if (matches.isEmpty()) h.small("No results yet",61,115,WHITE);
            int start=Math.max(0,pick-4);
            for (int i=start;i<Math.min(matches.size(),start+5);i++) {
                int y=53+(i-start)*30;
                String name=matches.get(i).title();
                h.box(9,y,104,27,6,i==pick ? RED : 0xff31313c);
                h.small(name.substring(0,Math.min(name.length(),17)),61,y+5,WHITE);
                if (name.length()>17) h.small(window(name.substring(17)),61,y+15,WHITE);
            }
            h.finish("< Back  "+confirm+" Play");
        } else {
            var frame=channel.pixels;
            if (!music && frame!=null) {
                for (int i=0;i<61;i++) System.arraycopy(frame,i*108,h.pixels,(50+i)*122+7,108);
            } else {
                h.box(35,54,52,52,26,RED);
                h.box(42,61,38,38,19,INK);
                for (int j=0;j<12;j++) h.box(56+j,70+j,1,22-j*2,0,WHITE);
            }
            h.small(window(t.title()),61,116,WHITE);
            h.small(!music && !t.sharing() ? "Click Share video" : window(t.artist()),61,127,0xffc7c7d4);
            h.box(12,140,98,3,1,0xff474751);
            if (t.duration()>0) h.box(12,140,(int)Math.clamp(98L*t.elapsed()/t.duration(),0,98),3,0,RED);
            h.small(time(t.elapsed())+" / "+time(t.duration()),61,148,WHITE);
            h.box(12,161,98,24,7,RED);
            h.label(selected==0 && t.playing() ? "Pause" : LABELS[selected],61,169,WHITE);
            h.small((selected+1)+"/9    Vol "+t.volume()+"%",61,193,WHITE);
            h.finish("< Home  "+confirm+" OK");
        }
    }
}
