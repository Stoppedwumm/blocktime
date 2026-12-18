package net.stoppedwumm.blocktime;

import java.util.Arrays;
import java.util.Random;

public final class ArcadeTest {
    private static long run(Arcade3D game, long time, int ticks) {
        for(int i=0;i<ticks;i++) game.tick(time+=50_000_000L);
        return time;
    }

    private static int frame(Arcade3D game) {
        var h=new Handset();
        game.draw(h);
        assert h.pixels[58*122+61]==0 && h.pixels[202*122+61]==0;
        assert Arrays.stream(h.pixels).distinct().count()>50;
        return Arrays.hashCode(h.pixels);
    }

    public static void main(String[] args) {
        long start=1_000_000_000L;
        var scene=new Arcade3D(new Random(25));
        for(boolean flight : new boolean[]{true,false}) {
            scene.reset(flight);
            scene.tick(start);
            int before=frame(scene);
            scene.advance(start+33_000_000L);
            assert before!=frame(scene);
            scene.freeze();
            int paused=frame(scene);
            scene.advance(start+7_000_000_000L);
            assert paused==frame(scene);
        }

        scene.reset(true);
        scene.tick(start);
        long now=run(scene,start,41);
        assert scene.score()==1;
        run(scene,now,1500);
        assert scene.over();
        scene.reset(true);
        scene.tick(start);
        scene.press(1);
        run(scene,start,41);
        assert scene.score()==0;

        scene.reset(false);
        scene.tick(start);
        now=run(scene,start,23);
        scene.press(2);
        assert scene.score()==1 && !scene.over();
        run(scene,now,22);
        scene.press(2);
        assert scene.score()==2;
        scene.press(2);
        assert scene.over();

        var arcade=new Arcade();
        var h=new Handset();
        arcade.menu();
        for(String title:new String[]{"Sky Relay","Glow Stack"}) {
            arcade.press(5);
            arcade.tick();
            arcade.draw(h,null,"Alt");
            assert h.labels.stream().anyMatch(label -> title.equals(label.text()));
            arcade.press(5);
            arcade.press(2);
            arcade.press(5);
            arcade.press(2);
        }
        assert arcade.press(3);
        System.out.println("Arcade motion, controls, pause, scoring and collisions passed");
    }
}
