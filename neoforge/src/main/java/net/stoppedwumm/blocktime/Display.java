package net.stoppedwumm.blocktime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.HumanoidArm;

final class Display extends Handset {
    private final Minecraft mc = Minecraft.getInstance();
    private final GuiGraphics g;
    Display(GuiGraphics g) { this.g = g; }

    void label(String s, int x, int y, int color) {
        String t = mc.font.plainSubstrByWidth(s, 100);
        g.drawString(mc.font,t,x-mc.font.width(t)/2,y,color,false);
    }

    void alert(String[] s, boolean muted, String key) {
        String text = key + "  " + s[1] + " / " + switch (s[0]) {
            case "incoming" -> "Incoming call";
            case "outgoing" -> "Ringing";
            default -> muted ? "Muted" : "Mic live";
        };
        int w = mc.font.width(text);
        box(6,6,w+18,18,8,INK);
        g.drawString(mc.font,text,15,11,muted ? WHITE : ORANGE,false);
    }

    void fill(int x, int y, int x2, int y2, int color) { g.fill(x,y,x2,y2,color); }
    void gradient(int x, int y, int x2, int y2, int a, int b) { g.fillGradient(x,y,x2,y2,a,b); }
    org.joml.Matrix3x2fStack pose() { return g.pose(); }
    int height() { return g.guiHeight(); }
    int width() { return g.guiWidth(); }
    boolean left() { return mc.player.getMainArm() == HumanoidArm.RIGHT; }
    float pitch() { return mc.player.getXRot(); }
    float yaw() { return mc.player.getYRot(); }
}
