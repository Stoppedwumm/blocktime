package net.stoppedwumm.blocktime;

import java.util.Arrays;

public final class CallsTest {
    public static void main(String[] args) {
        String face=Portrait.skin(1,(x,y)->x<40?0xffabcdef:x==40?0xff012345:0);
        assert Portrait.valid(face) && face.startsWith("s012345abcdef");
        assert !Portrait.valid("p"+"z".repeat(256));
        var edit=new Portrait(Portrait.BLANK);
        edit.press(5);
        assert edit.value().charAt(120)=='3';
        for (int i=0;i<8;i++) edit.press(1);
        edit.press(3);
        edit.press(5);
        assert edit.value().equals(Portrait.BLANK);
        edit.press(1);
        edit.press(4);
        edit.press(5);
        edit.press(1);
        edit.press(5);
        assert edit.value().charAt(242)=='1';
        var h=new Handset();
        var link=new Link();
        edit.editor(h,link);
        var calls=new Calls();
        link.picture=edit.value();
        for (String phase:new String[]{"incoming","outgoing","waiting","confirming"}) {
            calls.ringing(h,link,new String[]{phase,"Alice","",""},0,"Alt");
            assert h.labels.stream().anyMatch(l->l.text().equals("Alice"));
            if (phase.equals("confirming")) assert h.labels.stream().anyMatch(l->l.text().equals("Confirm"));
            if (phase.equals("incoming")) assert h.labels.stream().anyMatch(l->l.text().equals("Answer"));
        }
        assert Arrays.stream(h.pixels).anyMatch(p->p==Portrait.PALETTE[1]);
        System.out.println("Skin, pixel editor, undo, palette and call screens passed");
    }
}
