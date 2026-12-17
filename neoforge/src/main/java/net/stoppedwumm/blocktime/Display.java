package net.stoppedwumm.blocktime;

import java.util.Arrays;
import java.util.EnumMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.DynamicTexture;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Submits the case, illuminated glass and text in one hand-local coordinate frame. */
public final class Display {
    private static final int LIT = 0xf000f0;
    private static final EnumMap<Activity,Display> screens=new EnumMap<>(Activity.class);
    private final Handset panel = new Handset();
    private final int[] previous = new int[122*244];
    private final Identifier screen;
    private DynamicTexture texture;

    private Display(Activity activity) {
        screen=Identifier.fromNamespaceAndPath("blocktime","screen_"+activity.ordinal());
    }

    public static void submit(PoseStack pose, SubmitNodeCollector queue, int light) {
        submit(pose,queue,light,Activity.HIDDEN);
    }

    public static void submit(PoseStack pose, SubmitNodeCollector queue, int light,Activity remote) {
        screens.computeIfAbsent(remote,Display::new).render(pose,queue,light,remote);
    }

    private void render(PoseStack pose, SubmitNodeCollector queue, int light,Activity remote) {
        if (remote==Activity.HIDDEN) Phone.paint(panel);
        else panel.publicView(remote);
        var mc = Minecraft.getInstance();
        if (texture == null) {
            texture = new DynamicTexture("Blocktime display",122,244,true);
            mc.getTextureManager().register(screen,texture);
        }
        if (!Arrays.equals(previous, panel.pixels)) {
            var image = texture.getPixels();
            for (int i=0;i<previous.length;i++) image.setPixel(i%122,i/122,panel.pixels[i]);
            texture.upload();
            System.arraycopy(panel.pixels,0,previous,0,previous.length);
        }

        pose.pushPose();
        pose.translate(-61,-122,0);
        queue.submitCustomGeometry(pose,RenderTypes.textBackground(),(matrix,out) ->
            PhoneMesh.render((x,y,z,color) -> out.addVertex(matrix,x,y,z).setColor(color).setLight(light)));
        queue.submitCustomGeometry(pose,RenderTypes.text(screen),(matrix,out) -> {
            out.addVertex(matrix,0,244,.65f).setColor(-1).setUv(0,1).setLight(LIT);
            out.addVertex(matrix,122,244,.65f).setColor(-1).setUv(1,1).setLight(LIT);
            out.addVertex(matrix,122,0,.65f).setColor(-1).setUv(1,0).setLight(LIT);
            out.addVertex(matrix,0,0,.65f).setColor(-1).setUv(0,0).setLight(LIT);
        });
        pose.translate(0,0,.95f);
        for (var label : panel.labels) {
            pose.pushPose();
            pose.translate(label.x(),label.y(),0);
            pose.scale(label.scale(),label.scale(),1);
            String text = mc.font.plainSubstrByWidth(label.text(),100);
            queue.submitText(pose,-mc.font.width(text)/2f,0,
                Component.literal(text).getVisualOrderText(),false,Font.DisplayMode.NORMAL,LIT,label.color(),0,0);
            pose.popPose();
        }
        pose.popPose();
    }
}
