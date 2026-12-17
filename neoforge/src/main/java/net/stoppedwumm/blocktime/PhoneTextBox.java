package net.stoppedwumm.blocktime;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.network.chat.Component;
import static org.lwjgl.glfw.GLFW.*;

/** A transparent input screen routes keyboard events into the vanilla editor.
 * The only visual output is the texture on the held phone. */
final class PhoneTextBox extends Screen {
    private final EditBox field;
    private final Consumer<String> submit;
    private final int limit;

    static void edit(String title,String initial,int limit,Consumer<String> submit) {
        var mc=Minecraft.getInstance();
        if (mc.screen==null && Phone.held()) mc.setScreen(new PhoneTextBox(title,initial,limit,submit));
    }

    private PhoneTextBox(String title,String initial,int limit,Consumer<String> submit) {
        super(Component.literal(title));
        this.limit=limit;
        this.submit=submit;
        field=new EditBox(Minecraft.getInstance().font,200,20,this.title);
        field.setMaxLength(limit);
        field.setValue(initial);
        field.setFocused(true);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics,int x,int y,float delta) {}
    @Override public boolean charTyped(CharacterEvent input) { field.charTyped(input); return true; }
    @Override public boolean keyPressed(KeyEvent input) {
        switch (input.key()) {
            case GLFW_KEY_ESCAPE -> onClose();
            case GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER -> {
                String value=field.getValue();
                onClose();
                if (Phone.held()) submit.accept(value);
            }
            default -> field.keyPressed(input);
        }
        return true;
    }

    void draw(Handset h,Link link) {
        h.editor(title.getString(),field.getValue(),field.getCursorPosition(),limit,link);
    }
}
