package net.stoppedwumm.blocktime;

import java.util.Arrays;
import java.util.EnumMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/** Submits the case, illuminated glass and text in one hand-local coordinate frame. */
public final class Display {
    private static final int LIT = 0xf000f0;
    private static final EnumMap<Activity,Display> screens=new EnumMap<>(Activity.class);
    private final Handset panel = new Handset();
    private final int[] previous = new int[122*244];
    private final Identifier screen;
    private NativeImageBackedTexture texture;

    private Display(Activity activity) {
        screen=Identifier.of("blocktime","screen_"+activity.ordinal());
    }

    public static void submit(MatrixStack pose, OrderedRenderCommandQueue queue, int light) {
        submit(pose,queue,light,Activity.HIDDEN);
    }

    public static void submit(MatrixStack pose, OrderedRenderCommandQueue queue, int light,Activity remote) {
        screens.computeIfAbsent(remote,Display::new).render(pose,queue,light,remote);
    }

    private void render(MatrixStack pose, OrderedRenderCommandQueue queue, int light,Activity remote) {
        if (remote==Activity.HIDDEN) Phone.paint(panel);
        else panel.publicView(remote);
        var mc = MinecraftClient.getInstance();
        if (texture == null) {
            texture = new NativeImageBackedTexture("Blocktime display",122,244,true);
            mc.getTextureManager().registerTexture(screen,texture);
        }
        if (!Arrays.equals(previous, panel.pixels)) {
            var image = texture.getImage();
            for (int i=0;i<previous.length;i++) image.setColorArgb(i%122,i/122,panel.pixels[i]);
            texture.upload();
            System.arraycopy(panel.pixels,0,previous,0,previous.length);
        }

        pose.push();
        pose.translate(-61,-122,0);
        queue.submitCustom(pose,RenderLayers.textBackground(),(matrix,out) ->
            PhoneMesh.render((x,y,z,color) -> out.vertex(matrix,x,y,z).color(color).light(light)));
        queue.submitCustom(pose,RenderLayers.text(screen),(matrix,out) -> {
            out.vertex(matrix,0,244,.65f).color(-1).texture(0,1).light(LIT);
            out.vertex(matrix,122,244,.65f).color(-1).texture(1,1).light(LIT);
            out.vertex(matrix,122,0,.65f).color(-1).texture(1,0).light(LIT);
            out.vertex(matrix,0,0,.65f).color(-1).texture(0,0).light(LIT);
        });
        pose.translate(0,0,.95f);
        for (var label : panel.labels) {
            pose.push();
            pose.translate(label.x(),label.y(),0);
            pose.scale(label.scale(),label.scale(),1);
            String text = mc.textRenderer.trimToWidth(label.text(),100);
            queue.submitText(pose,-mc.textRenderer.getWidth(text)/2f,0,
                Text.literal(text).asOrderedText(),false,TextRenderer.TextLayerType.NORMAL,LIT,label.color(),0,0);
            pose.pop();
        }
        pose.pop();
    }
}
