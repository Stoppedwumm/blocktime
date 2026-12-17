package net.stoppedwumm.blocktime;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import org.joml.Matrix3x2fStack;

abstract class Handset {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    static final int WHITE = 0xfffafaff, ORANGE = 0xffff843a, INK = 0xff111421;
    private static final int[] COLORS = {0xff20bd61,0xff347eff,0xff67657d,0xfff35078,0xff7357ef,0xffda7927};
    abstract void fill(int x, int y, int x2, int y2, int color);
    abstract void gradient(int x, int y, int x2, int y2, int top, int base);
    abstract void label(String text, int x, int y, int color);
    abstract Matrix3x2fStack pose();
    abstract int height();
    abstract int width();
    abstract boolean left();
    abstract float pitch();
    abstract float yaw();

    final void box(int x, int y, int w, int h, int r, int color) {
        fill(x, y+r, x+w, y+h-r, color);
        for (int i=0; i<r; i++) {
            int dx = r - (int)Math.round(Math.sqrt(r*r - Math.pow(r-i-.5,2)));
            fill(x+dx,y+i,x+w-dx,y+i+1,color);
            fill(x+dx,y+h-i-1,x+w-dx,y+h-i,color);
        }
    }

    // Orthographic projection of parallel rounded cross-sections of the case.
    // The local X, Y and depth axes all rotate with the same yaw and pitch.
    private void frame(String title, Link link) {
        var m = pose();
        m.pushMatrix();
        float t = (System.nanoTime() % 60000000000L) / 1e9f;
        int side = left() ? 1 : -1;
        float ry = side * (.32f + .035f * (float)Math.sin(t*1.57 + Math.toRadians(yaw())));
        float rx = .20f + .08f * (float)Math.sin(Math.toRadians(pitch()));
        float sx = (float)Math.sin(rx), cx = (float)Math.cos(rx);
        float sy = (float)Math.sin(ry), cy = (float)Math.cos(ry);
        float scale = Math.min(1.35f, Math.min((height()-22)/262f, width()/340f));
        m.translate(left() ? 11+67*scale : width()-11-67*scale, height()-10-133*scale);
        m.scale(scale,scale);
        m.rotate(-side * .045f);
        // Screen basis after rotating the physical slab around Y then X.
        m.mul(new org.joml.Matrix3x2f(cy, sx*sy, 0, cx, 0, 0));
        m.translate(-61,-122);
        float dx = -sy/cy, dy = sx/(cx*cy);
        int[] metal = {0xff402015,0xff93401f,0xffce5722,0xffffac65,0xfffd8633,0xffb54818,0xffffc087};
        for (int i=0;i<metal.length;i++) {
            float depth = (metal.length-1-i)*2.5f;
            m.pushMatrix();
            m.translate(depth*dx,depth*dy);
            box(0,0,122,244,20,metal[i]);
            m.popMatrix();
        }
        int edge = left() ? -6 : 122;
        for (int y : new int[]{44,76,103}) {
            int length = y==44 ? 13 : 21;
            box(edge-1,y+1,7,length+2,3,0xff602912);
            box(edge,y,5,length,2,0xfff58037);
            box(edge+1,y,2,length-2,1,0xffffc58a);
        }
        box(2,2,118,240,18,0xff050507);
        box(5,5,112,234,16,0xff17203a);
        gradient(5,27,117,218,0xff17203a,0xff733432);
        gradient(5,218,117,224,0xff733432,0xff17203a);
        label(CLOCK.format(LocalTime.now()),26,14,WHITE);
        box(44,11,35,12,6,0xff000000);
        box(69,15,4,4,2,(link.state[0].equals("direct") || link.state[0].equals("room")) && !link.muted ? ORANGE : 0xff21304b);
        for (int i=0;i<4;i++) fill(85+i*3,21-2*(i+1),87+i*3,21, link.state[0].equals("offline") ? 0xff697087 : WHITE);
        box(99,14,11,7,2,WHITE);
        label(title,61,34,WHITE);
    }

    private void finish(String caption) {
        label(caption,61,215,WHITE);
        box(42,231,38,3,1,WHITE);
        pose().popMatrix();
    }

    void contacts(String title, String[] rows, int selected, Link link, String confirm, String footer, boolean code) {
        frame(title,link);
        if (code) {
            label("Friend code",61,73,WHITE);
            for (int i=0;i<8;i++) {
                int x = 17 + 12*i + (i>=4 ? 4 : 0);
                box(x-5,98,11,23,3,i==selected ? WHITE : INK);
                label(rows[0].substring(i,i+1),x,106,i==selected ? INK : WHITE);
            }
            label("Left / right",61,141,WHITE);
            label("Move cursor",61,154,WHITE);
        } else list(rows,selected,60);
        label(link.notice.isEmpty() ? footer : link.notice,61,195,WHITE);
        finish(code ? confirm : confirm+"  Select");
    }

    private void list(String[] items, int selected, int top) {
        int pick = Math.min(selected,items.length-1);
        int start = Math.max(0,pick-4);
        for (int i=start; i<Math.min(items.length,start+5); i++) {
            int y = top + (i-start)*26;
            box(10,y,102,22,7,i==pick ? WHITE : 0x99141928);
            label(items[i].replace(":", " / "),61,y+7,i==pick ? INK : WHITE);
        }
    }

    void draw(String page, String[] items, int selected, String[] state, Link link, String confirm) {
        frame(page.equals("Home") ? "Blocktime" : Phone.camera ? Phone.selfie ? "Front lens" : "Rear lens" : page,link);
        if (page.equals("Home")) {
            for (int i=0;i<6;i++) {
                int x = 35+52*(i%2), y = 64+49*(i/2);
                var m = pose();
                m.pushMatrix();
                m.translate(x,y);
                m.scale(.81f,.81f);
                m.translate(-x,-y);
                box(x-18,y-15,37,36,10,0x99000000);
                if (selected == i) box(x-21,y-21,42,42,13,WHITE);
                box(x-18,y-18,36,36,10,COLORS[i]);
                box(x-13,y-17,26,2,1,0x55ffffff);
                if (i<2) {
                    if (i==0) {
                        for(int j=0;j<14;j++) box(x-9+j,y-9+j,5,5,2,WHITE);
                        box(x-10,y-10,9,7,3,WHITE);
                        box(x+3,y+1,7,9,3,WHITE);
                    } else for (int a : new int[]{-6,6}) {
                        box(x+a-4,y-8,8,8,4,WHITE);
                        box(x+a-5,y+2,10,7,3,WHITE);
                    }
                } else if (i<4) {
                    box(x-11,y-7,22,16,4,WHITE);
                    box(x-6,y-10,10,5,2,WHITE);
                    box(x-6,y-5,12,12,6,INK);
                    box(x-3,y-2,6,6,3,i==2 ? 0xff82bfff : ORANGE);
                } else if (i==4) {
                    box(x-6,y-11,12,12,6,WHITE);
                    box(x-11,y+3,22,9,4,WHITE);
                } else {
                    box(x-12,y-8,24,17,3,WHITE);
                    for (int j=0;j<10;j++) {
                        fill(x-10+j,y-6+j,x-8+j,y-4+j,COLORS[i]);
                        fill(x+8-j,y-6+j,x+10-j,y-4+j,COLORS[i]);
                    }
                    var book = link.book;
                    if (book != null && !book.inbox().isEmpty()) {
                        box(x+8,y-22,17,17,8,0xffec2642);
                        label(book.inbox().size()>9 ? "9+" : ""+book.inbox().size(),x+16,y-17,WHITE);
                    }
                }
                m.popMatrix();
                label(items[i],x,y+19,WHITE);
            }
            label(!link.notice.isEmpty() ? link.notice : state[0].equals("idle") ? "Connected" : "Offline",61,199,WHITE);
        } else {
            if (page.equals("Call")) {
                label(state[1],61,58,WHITE);
                label(switch(state[0]) {
                    case "incoming" -> "Incoming";
                    case "outgoing" -> "Ringing...";
                    default -> link.muted ? "Muted" : "Mic live";
                },61,74,ORANGE);
            }
            list(items,selected,page.equals("Call") ? 100 : 60);
            if (!page.equals("Call")) label(link.notice.isEmpty() ? "<  Home" : link.notice,61,195,WHITE);
        }
        finish(confirm+"  Select");
    }
}
