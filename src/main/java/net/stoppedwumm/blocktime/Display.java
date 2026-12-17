package net.stoppedwumm.blocktime;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Arm;

final class Display {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final int WHITE = 0xfffafaff, ORANGE = 0xffff843a, INK = 0xff111421;
    private static final int[] COLORS = {0xff20bd61,0xff347eff,0xff67657d,0xfff35078};
    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final DrawContext g;
    Display(DrawContext g) { this.g = g; }

    private void box(int x, int y, int w, int h, int r, int color) {
        g.fill(x, y+r, x+w, y+h-r, color);
        for (int i=0; i<r; i++) {
            int dx = r - (int)Math.round(Math.sqrt(r*r - Math.pow(r-i-.5,2)));
            g.fill(x+dx,y+i,x+w-dx,y+i+1,color);
            g.fill(x+dx,y+h-i-1,x+w-dx,y+h-i,color);
        }
    }

    private void label(String s, int x, int y, int color) {
        String t = mc.textRenderer.trimToWidth(s, 100);
        g.drawText(mc.textRenderer,t,x-mc.textRenderer.getWidth(t)/2,y,color,false);
    }

    void alert(String[] s, boolean muted, String key) {
        String text = key + "  " + s[1] + " / " + switch (s[0]) {
            case "incoming" -> "Incoming call";
            case "outgoing" -> "Ringing";
            default -> muted ? "Muted" : "Mic live";
        };
        int w = mc.textRenderer.getWidth(text);
        box(6,6,w+18,18,8,INK);
        g.drawText(mc.textRenderer,text,15,11,muted ? WHITE : ORANGE,false);
    }

    void draw(String page, String[] items, int selected, String[] state, Link link, String confirm) {
        var m = g.getMatrices();
        m.pushMatrix();
        int h = g.getScaledWindowHeight();
        float scale = Math.min(1.35f, (h-24)/244f);
        boolean left = mc.player.getMainArm() == Arm.RIGHT;
        m.translate(left ? 10f : g.getScaledWindowWidth()-10-122*scale, h-12-244*scale);
        m.scale(scale,scale);
        box(-2,48,126,22,2,0xffa74519);
        box(-2,78,5,21,2,ORANGE);
        box(0,0,122,244,20,ORANGE);
        box(2,2,118,240,18,0xff050507);
        box(5,5,112,234,16,0xff17203a);
        g.fillGradient(5,27,117,218,0xff17203a,0xff733432);
        g.fillGradient(5,218,117,224,0xff733432,0xff17203a);
        label(CLOCK.format(LocalTime.now()),26,14,WHITE);
        box(44,11,35,12,6,0xff000000);
        box(69,15,4,4,2,page.equals("Call") && !link.muted ? ORANGE : 0xff21304b);
        for (int i=0;i<4;i++) g.fill(85+i*3,21-2*(i+1),87+i*3,21, state[0].equals("offline") ? 0xff697087 : WHITE);
        box(99,14,11,7,2,WHITE);
        label(page.equals("Home") ? "Blocktime" : Phone.camera ? Phone.selfie ? "Front lens" : "Rear lens" : page,61,37,WHITE);
        if (page.equals("Home")) {
            for (int i=0;i<4;i++) {
                int x = 35+52*(i%2), y = 81+60*(i/2);
                if (selected == i) box(x-21,y-21,42,42,13,WHITE);
                box(x-18,y-18,36,36,10,COLORS[i]);
                if (i<2) {
                    if (i==0) {
                        for(int j=0;j<14;j++) box(x-9+j,y-9+j,5,5,2,WHITE);
                        box(x-10,y-10,9,7,3,WHITE);
                        box(x+3,y+1,7,9,3,WHITE);
                    } else for (int a : new int[]{-6,6}) {
                        box(x+a-4,y-8,8,8,4,WHITE);
                        box(x+a-5,y+2,10,7,3,WHITE);
                    }
                } else {
                    box(x-11,y-7,22,16,4,WHITE);
                    box(x-6,y-10,10,5,2,WHITE);
                    box(x-6,y-5,12,12,6,INK);
                    box(x-3,y-2,6,6,3,i==2 ? 0xff82bfff : ORANGE);
                }
                label(items[i],x,y+24,WHITE);
            }
            label(!link.notice.isEmpty() ? link.notice : state[0].equals("idle") ? "Connected" : "Offline",61,190,WHITE);
        } else {
            if (page.equals("Call")) {
                label(state[1],61,58,WHITE);
                label(switch(state[0]) {
                    case "incoming" -> "Incoming";
                    case "outgoing" -> "Ringing...";
                    default -> link.muted ? "Muted" : "Mic live";
                },61,74,ORANGE);
            }
            int pick = Math.min(selected,items.length-1);
            int start = Math.max(0,pick-4);
            for (int i=start; i<Math.min(items.length,start+5); i++) {
                int y = (page.equals("Call") ? 100 : 60) + (i-start)*26;
                box(10,y,102,22,7,i==pick ? WHITE : 0x99141928);
                label(items[i].replace(":", "  /  "),61,y+7,i==pick ? INK : WHITE);
            }
            if (!page.equals("Call")) label(link.notice.isEmpty() ? "<  Home" : link.notice,61,195,WHITE);
        }
        label(confirm+"  Select",61,212,WHITE);
        box(42,231,38,3,1,WHITE);
        m.popMatrix();
    }
}
