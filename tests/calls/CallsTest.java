package net.stoppedwumm.blocktime;

import java.util.Arrays;
import java.net.http.WebSocket;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;

public final class CallsTest {
    private static void handshake(String scenario) {
        var sent = new ArrayList<String>();
        WebSocket ws = (WebSocket) Proxy.newProxyInstance(CallsTest.class.getClassLoader(),
            new Class<?>[]{WebSocket.class}, (proxy, method, args) -> {
                if (method.getName().equals("sendText")) {
                    sent.add(args[0].toString());
                    return CompletableFuture.completedFuture(proxy);
                }
                return null;
            });
        var link = new Link();
        link.onOpen(ws);
        String id = "a".repeat(24);
        link.onText(ws,"calls|2|everyone",true);
        link.onText(ws,"idle|||",true);
        link.command(scenario.equals("friend") ? "dial 12345678 Bob" : "call bob");
        link.onText(ws,"card|"+id+"|Bob|",true);
        link.onText(ws,"outgoing|Bob||",true);
        if (scenario.equals("cancel")) link.command("leave");
        String reply = scenario.equals("stale") ? "b".repeat(24) : id;
        link.onText(ws,"reply|"+reply+"|accepted",true);
        if (scenario.equals("disconnect")) link.close();
        for (int i=0;i<2;i++) link.onText(ws,"confirming|Bob||",true);
        long count = sent.stream().filter(s -> s.equals("confirm "+id)).count();
        assert count == (scenario.equals("username") || scenario.equals("friend") ? 1 : 0) : sent;
    }

    private static void microphoneConversion() {
        for(int hz:new int[]{16000,44100,48000}) for(int channels:new int[]{1,2}) {
            byte[] raw=new byte[hz/50*channels*2];
            for(int i=0;i<raw.length/2;i++) {
                int sample=(i%channels==0?12000:6000)*(i<raw.length/4?1:-1);
                raw[2*i]=(byte)sample;
                raw[2*i+1]=(byte)(sample>>8);
            }
            byte[] voice=Microphones.mono(raw,channels);
            assert voice.length==640;
            for(int i=0;i<320;i++) {
                int sample=(voice[2*i]&255)|(voice[2*i+1]<<8);
                assert sample==(channels==1?12000:9000)*(i<160?1:-1);
            }
        }
    }

    public static void main(String[] args) {
        microphoneConversion();
        for (String scenario : new String[]{"username","friend","cancel","stale","disconnect"})
            handshake(scenario);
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
            assert h.labels.stream().noneMatch(l->l.text().equals("Confirm"));
            if (phase.equals("incoming")) assert h.labels.stream().anyMatch(l->l.text().equals("Answer"));
        }
        assert Arrays.stream(h.pixels).anyMatch(p->p==Portrait.PALETTE[1]);
        System.out.println("Skin, pixel editor, undo, palette and call screens passed");
    }
}
