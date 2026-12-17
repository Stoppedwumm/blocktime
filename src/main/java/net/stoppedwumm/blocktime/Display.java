package net.stoppedwumm.blocktime;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Arm;

final class Display extends Handset {
    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final DrawContext g;
    Display(DrawContext g) { this.g = g; }

    void label(String s, int x, int y, int color) {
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

    void fill(int x, int y, int x2, int y2, int color) { g.fill(x,y,x2,y2,color); }
    void gradient(int x, int y, int x2, int y2, int a, int b) { g.fillGradient(x,y,x2,y2,a,b); }
    org.joml.Matrix3x2fStack pose() { return g.getMatrices(); }
    int height() { return g.getScaledWindowHeight(); }
    int width() { return g.getScaledWindowWidth(); }
    boolean left() { return mc.player.getMainArm() == Arm.RIGHT; }
    float pitch() { return mc.player.getPitch(); }
    float yaw() { return mc.player.getYaw(); }
}
