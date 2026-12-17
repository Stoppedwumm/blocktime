package net.stoppedwumm.blocktime;

import java.util.function.Consumer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.input.CharInput;
import net.minecraft.text.Text;
import static org.lwjgl.glfw.GLFW.*;

/** A transparent input screen routes keyboard events into the vanilla editor.
 * The only visual output is the texture on the held phone. */
final class PhoneTextBox extends Screen {
    private final TextFieldWidget field;
    private final Consumer<String> submit;
    private final int limit;

    static void edit(String title,String initial,int limit,Consumer<String> submit) {
        var mc=MinecraftClient.getInstance();
        if (mc.currentScreen==null && Phone.held()) mc.setScreen(new PhoneTextBox(title,initial,limit,submit));
    }

    private PhoneTextBox(String title,String initial,int limit,Consumer<String> submit) {
        super(Text.literal(title));
        this.limit=limit;
        this.submit=submit;
        field=new TextFieldWidget(MinecraftClient.getInstance().textRenderer,200,20,this.title);
        field.setMaxLength(limit);
        field.setText(initial);
        field.setFocused(true);
    }

    @Override public boolean shouldPause() { return false; }
    @Override public void renderBackground(DrawContext graphics,int x,int y,float delta) {}
    @Override public boolean charTyped(CharInput input) { field.charTyped(input); return true; }
    @Override public boolean keyPressed(KeyInput input) {
        switch (input.key()) {
            case GLFW_KEY_ESCAPE -> close();
            case GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER -> {
                String value=field.getText();
                close();
                if (Phone.held()) submit.accept(value);
            }
            default -> field.keyPressed(input);
        }
        return true;
    }

    void draw(Handset h,Link link) {
        h.editor(title.getString(),field.getText(),field.getCursor(),limit,link);
    }
}
