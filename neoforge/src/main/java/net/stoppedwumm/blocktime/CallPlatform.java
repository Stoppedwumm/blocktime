package net.stoppedwumm.blocktime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.resources.Identifier;

final class CallPlatform {
    private static Identifier cached;
    private static String face="";
    private static final java.util.ArrayList<SimpleSoundInstance> playing=new java.util.ArrayList<>();

    static String skin() {
        var mc=Minecraft.getInstance();
        var id=mc.player.getSkin().body().texturePath();
        if (id.equals(cached)) return face;
        try {
            if (mc.getTextureManager().getTexture(id) instanceof DynamicTexture texture) {
                var image=texture.getPixels();
                if (image==null) return "";
                face=extract(image);
            } else {
                try (var stream=mc.getResourceManager().open(id); var image=NativeImage.read(stream)) {
                    face=extract(image);
                }
            }
            cached=id;
            return face;
        } catch (java.io.IOException | RuntimeException e) { return ""; }
    }

    private static String extract(NativeImage image) {
        if (image.getWidth()<64 || image.getHeight()<32) return "";
        return Portrait.skin(image.getWidth()/64,image::getPixel);
    }

    static void stop() {
        for (var sound:playing) Minecraft.getInstance().getSoundManager().stop(sound);
        playing.clear();
    }

    static void note(int tune,int pitch) {
        var instrument=switch(tune) {
            case 0 -> SoundEvents.NOTE_BLOCK_BELL;
            case 1 -> SoundEvents.NOTE_BLOCK_CHIME;
            case 2 -> SoundEvents.NOTE_BLOCK_PLING;
            default -> SoundEvents.NOTE_BLOCK_HARP;
        };
        var sound=SimpleSoundInstance.forUI(instrument.value(),(float)Math.pow(2,pitch/12.0),.38f);
        playing.add(sound);
        Minecraft.getInstance().getSoundManager().play(sound);
    }
}
