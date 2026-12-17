package net.stoppedwumm.blocktime;

import java.util.HashMap;
import java.util.function.IntConsumer;

/** Accessed on the Minecraft client thread. Heartbeats also cover new tracking clients. */
final class Presence {
    private record Seen(Activity activity,long until) {}
    private static final HashMap<Integer,Seen> nearby=new HashMap<>();
    private static Object world;
    private static long tick, sent;
    private static Activity last=Activity.HIDDEN;

    static void receive(int entity,int code) {
        Activity next=Activity.from(code);
        if (next==Activity.HIDDEN) nearby.remove(entity);
        else if (nearby.size()<512 || nearby.containsKey(entity))
            nearby.put(entity,new Seen(next,tick+120));
    }
    static Activity activity(int id) {
        Seen seen=nearby.get(id);
        return seen==null ? Activity.HIDDEN : seen.activity;
    }
    static void update(Object level,boolean supported,Activity current,IntConsumer send) {
        tick++;
        if (level!=world || !supported) {
            nearby.clear();
            last=Activity.HIDDEN;
            world=level;
            sent=tick-40;
        }
        if (!supported || level==null) return;
        if (tick%10==0) nearby.values().removeIf(s->s.until<=tick);
        if (tick-sent<3 || (last==current && (last==Activity.HIDDEN || tick-sent<40))) return;
        send.accept(current.ordinal());
        last=current;
        sent=tick;
    }
}
