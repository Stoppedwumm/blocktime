package net.stoppedwumm.blocktime;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;

final class CallPlatform {
    private static Identifier cached;
    private static String face="";
    private static final java.util.ArrayList<PositionedSoundInstance> playing=new java.util.ArrayList<>();

    static String skin() {
        var mc=MinecraftClient.getInstance();
        var id=mc.player.getSkin().body().texturePath();
        if (id.equals(cached)) return face;
        try {
            if (mc.getTextureManager().getTexture(id) instanceof NativeImageBackedTexture texture) {
                var image=texture.getImage();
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
        return Portrait.skin(image.getWidth()/64,image::getColorArgb);
    }

    static void stop() {
        for (var sound:playing) MinecraftClient.getInstance().getSoundManager().stop(sound);
        playing.clear();
    }

    static void note(int tune,int pitch) {
        var instrument=switch(tune) {
            case 0 -> SoundEvents.BLOCK_NOTE_BLOCK_BELL;
            case 1 -> SoundEvents.BLOCK_NOTE_BLOCK_CHIME;
            case 2 -> SoundEvents.BLOCK_NOTE_BLOCK_PLING;
            default -> SoundEvents.BLOCK_NOTE_BLOCK_HARP;
        };
        var sound=PositionedSoundInstance.ui(instrument.value(),(float)Math.pow(2,pitch/12.0),.38f);
        playing.add(sound);
        MinecraftClient.getInstance().getSoundManager().play(sound);
    }
}
