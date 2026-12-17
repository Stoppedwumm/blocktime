package net.stoppedwumm.blocktime;

import java.util.*;
import static net.stoppedwumm.blocktime.Handset.*;

final class Recipes {
    record Card(String result, String station, int width, List<List<String>> slots) {}
    private enum Mode { SEARCH, RESULTS, DETAIL }
    private static final String[] KEYS="A B C D E F G H I J K L M N O P Q R S T U V W X Y Z _ DEL Go Out".split(" ");
    private static final int BLUE=0xff2667d8;
    private List<Card> all=List.of(), hits=List.of();
    private Mode mode;
    private String query;
    private int cursor, pick, slot, option;

    void close() { all=hits=List.of(); }
    void open(List<Card> cards) {
        all=hits=cards;
        query="";
        cursor=28;
        pick=0;
        mode=Mode.SEARCH;
    }

    private void filter() {
        String q=query.toLowerCase(Locale.ROOT);
        hits=all.stream().filter(c -> c.result().toLowerCase(Locale.ROOT).contains(q)).toList();
        pick=0;
    }

    private void moveSlot(int delta) {
        var slots=hits.get(pick).slots();
        option=0;
        for (int i=0;i<slots.size();i++) {
            slot=Math.floorMod(slot+delta,slots.size());
            if (!slots.get(slot).isEmpty()) break;
        }
    }

    boolean press(int key) {
        switch (mode) {
            case SEARCH -> {
                if (key==3 && cursor%6==0) return true;
                if (key!=5) cursor=Math.floorMod(cursor+switch(key) {
                    case 1 -> -6; case 2 -> 6; case 3 -> -1; default -> 1;
                },30);
                else if (cursor==29) return true;
                else if (cursor==28) {
                    if (!hits.isEmpty()) mode=Mode.RESULTS;
                } else {
                    if (cursor==27) query=query.substring(0,Math.max(0,query.length()-1));
                    else if (query.length()<15) query+=cursor==26 ? " " : KEYS[cursor];
                    filter();
                }
            }
            case RESULTS -> {
                if (key==3) mode=Mode.SEARCH;
                else if (key>=4) {
                    mode=Mode.DETAIL;
                    slot=-1;
                    moveSlot(1);
                } else pick=Math.floorMod(pick+(key==1 ? -1 : 1),hits.size());
            }
            case DETAIL -> {
                if (key==3) mode=Mode.RESULTS;
                else if (key==1 || key==2) moveSlot(key==1 ? -1 : 1);
                else option=(option+1)%Math.max(1,hits.get(pick).slots().get(slot).size());
            }
        }
        return false;
    }

    void draw(Handset h,Link link,String confirm) {
        h.frame("Recipes",link);
        h.box(6,46,110,164,9,WHITE);
        if (mode==Mode.DETAIL) {
            Card c=hits.get(pick);
            String title=c.result();
            h.small(title.substring(0,Math.min(title.length(),16)),61,49,BLUE);
            if (title.length()>16) h.small(title.substring(16),61,57,BLUE);
            h.small(c.station(),61,67,INK);
            int cols=c.width(), rows=(c.slots().size()+cols-1)/cols;
            int size=Math.min(25,75/Math.max(cols,rows));
            for (int i=0;i<c.slots().size();i++) {
                int x=61-cols*size/2+i%cols*size,y=115-rows*size/2+i/cols*size;
                h.box(x,y,size-2,size-2,4,i==slot ? BLUE : 0xffe3ebfa);
                if (!c.slots().get(i).isEmpty())
                    h.label(""+(i+1),x+size/2-1,y+size/2-5,i==slot ? WHITE : INK);
            }
            var options=c.slots().get(slot);
            String name=options.isEmpty() ? "Unknown" : options.get(option);
            for (int i=0;i<Math.min(3,(name.length()+15)/16);i++)
                h.small(name.substring(i*16,Math.min(name.length(),i*16+16)),61,158+i*10,INK);
            h.small(options.size()>1 ? "> Option "+(option+1)+"/"+options.size() : "Up / down: slot",61,192,BLUE);
            h.finish("< Results");
            return;
        }
        int[] colors={BLUE,0xffdb4034,0xffcf8800,BLUE,0xff14864a,0xffdb4034};
        for (int i=0;i<6;i++) h.label("Search".substring(i,i+1),43+7*i,54,colors[i]);
        h.box(10,69,102,19,9,0xffe5ecf7);
        h.label(query.isEmpty() ? "All recipes" : query,61,75,INK);
        if (mode==Mode.SEARCH) {
            h.small(all.isEmpty() ? "No recipes unlocked" : hits.size()+" results",61,94,BLUE);
            for (int i=0;i<30;i++) {
                int x=11+i%6*17,y=106+i/6*20;
                h.box(x,y,16,18,4,i==cursor ? BLUE : 0xffe9eef6);
                h.small(KEYS[i],x+8,y+6,i==cursor ? WHITE : INK);
            }
            h.finish("Go: list  Out: exit");
        } else {
            int start=Math.max(0,pick-4);
            for (int i=start;i<Math.min(start+5,hits.size());i++) {
                int y=93+(i-start)*21;
                if (pick==i) h.box(9,y,104,19,5,0xffdae8ff);
                h.small(hits.get(i).result(),61,y+2,BLUE);
                h.small(hits.get(i).station(),61,y+11,INK);
            }
            h.small((pick+1)+" / "+hits.size(),61,199,INK);
            h.finish("< Search  "+confirm);
        }
    }
}
