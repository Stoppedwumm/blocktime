package net.stoppedwumm.blocktime;

import java.util.ArrayList;

public final class PresenceTest {
    public static void main(String[] args) {
        Object world=new Object();
        var sent=new ArrayList<Integer>();
        Presence.update(world,false,Activity.MESSAGES,sent::add);
        assert sent.isEmpty();
        Presence.update(world,true,Activity.MESSAGES,sent::add);
        assert sent.size()==1 && sent.getFirst()==Activity.MESSAGES.ordinal();
        for(int i=0;i<40;i++) Presence.update(world,true,Activity.MESSAGES,sent::add);
        assert sent.size()==2;
        Presence.receive(10,Activity.SELFIE.ordinal());
        Presence.receive(12,Activity.TYPING.ordinal());
        assert Presence.activity(10)==Activity.SELFIE && Presence.activity(12)==Activity.TYPING;
        Presence.receive(12,255);
        assert Presence.activity(12)==Activity.HIDDEN;
        for(int i=0;i<135;i++) Presence.update(world,true,Activity.HIDDEN,sent::add);
        assert sent.size()==3 && sent.getLast()==0;
        assert Presence.activity(10)==Activity.HIDDEN;
        Presence.receive(20,Activity.CALL.ordinal());
        Presence.update(new Object(),true,Activity.HIDDEN,sent::add);
        assert Presence.activity(20)==Activity.HIDDEN;
        var panel=new Handset();
        for (var a:Activity.values()) {
            panel.publicView(a);
            assert panel.labels.stream().anyMatch(l->l.text().equals(a.label));
        }
        System.out.println("Optional channel, heartbeats, expiry, world changes and public screens passed");
    }
}
