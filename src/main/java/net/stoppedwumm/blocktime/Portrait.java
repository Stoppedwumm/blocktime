package net.stoppedwumm.blocktime;

import java.util.*;
import java.util.function.IntBinaryOperator;
import static net.stoppedwumm.blocktime.Handset.*;

final class Portrait {
    static final int[] PALETTE={0xff161827,0xff49516b,0xffa4acbf,0xffffffff,
        0xffe53652,0xffff8447,0xffffd754,0xff8edd49,
        0xff22b77d,0xff2bdddf,0xff3286f7,0xff503bc6,
        0xffb358e1,0xffff79ac,0xff995438,0xffffcc95};
    static final String BLANK="p"+"0".repeat(256);
    private final char[] draft;
    private int x=7,y=7,ink=3;
    private final Deque<Integer> undo=new ArrayDeque<>();

    Portrait(String previous) { draft=previous.substring(1).toCharArray(); }
    static boolean valid(String picture) { return picture.matches("s[0-9a-f]{384}|p[0-9a-f]{256}"); }

    static String skin(int scale,IntBinaryOperator pixel) {
        var rgb=new byte[192];
        for (int i=0;i<64;i++) {
            int x=(8+i%8)*scale, y=(8+i/8)*scale;
            int base=pixel.applyAsInt(x,y), hat=pixel.applyAsInt(x+32*scale,y);
            int alpha=hat>>>24;
            for (int j=0;j<3;j++) {
                int shift=16-8*j;
                rgb[3*i+j]=(byte)((((hat>>>shift)&255)*alpha+((base>>>shift)&255)*(255-alpha))/255);
            }
        }
        return "s"+HexFormat.of().formatHex(rgb);
    }

    static void draw(Handset h,String image,String name,int center,int size) {
        int left=61-size/2,top=center-size/2;
        h.box(left-3,top-3,size+6,size+6,5,WHITE);
        if (image.isEmpty()) {
            h.box(left,top,size,size,4,0xff6964cc);
            h.label(name.isEmpty()?"?":name.substring(0,1).toUpperCase(Locale.ROOT),61,center-4,WHITE);
            return;
        }
        boolean skin=image.charAt(0)=='s';
        int n=skin?8:16, step=size/n;
        for (int i=0;i<n*n;i++) {
            int color=skin ? 0xff000000|Integer.parseInt(image,1+i*6,7+i*6,16)
                : PALETTE[Character.digit(image.charAt(i+1),16)];
            h.box(left+i%n*step,top+i/n*step,step,step,0,color);
        }
    }

    String value() { return "p"+new String(draft); }

    // Rows 0-15 draw, 16 selects paint, 17 contains undo, save and cancel.
    int press(int key) {
        if (key==1 || key==2) y=Math.floorMod(y+(key==1?-1:1),18);
        else if (key==3 || key==4) {
            int direction=key==3 ? -1 : 1;
            x=y==17 ? Math.floorMod(x/6+direction,3)*6 : Math.floorMod(x+direction,16);
        } else if (y==16) ink=x;
        else if (y==17) {
            if (x>=6) return x<12 ? 1 : -1;
            if (!undo.isEmpty()) {
                int old=undo.pop();
                draft[old>>4]=Character.forDigit(old&15,16);
            }
        } else {
            int i=y*16+x;
            char paint=Character.forDigit(ink,16);
            if (draft[i]!=paint) {
                if (undo.size()==512) undo.removeLast();
                undo.push((i<<4)|Character.digit(draft[i],16));
                draft[i]=paint;
            }
        }
        return 0;
    }

    void editor(Handset h,Link link) {
        h.frame("Pixel art",link);
        for (int i=0;i<256;i++) {
            int u=13+i%16*6,v=48+i/16*6;
            h.box(u,v,6,6,0,PALETTE[Character.digit(draft[i],16)]);
            if (i==y*16+x) {
                h.box(u,v,6,6,0,WHITE);
                h.box(u+1,v+1,4,4,0,INK);
                h.box(u+2,v+2,2,2,0,PALETTE[ink]);
            }
        }
        for (int i=0;i<16;i++) {
            int u=13+i*6;
            if (y==16 && x==i) h.box(u-1,151,8,16,2,WHITE);
            h.box(u,153,6,12,0,PALETTE[i]);
            if (ink==i) h.box(u,169,6,3,1,WHITE);
        }
        for (int i=0;i<3;i++) {
            boolean focus=y==17 && x/6==i;
            h.box(10+35*i,181,32,21,5,focus ? WHITE : INK);
            h.small(new String[]{"Undo","Save","Cancel"}[i],26+35*i,188,focus ? INK : WHITE);
        }
        h.finish(y==16?"Select color":y==17?"Confirm action":"Down to palette");
    }
}
