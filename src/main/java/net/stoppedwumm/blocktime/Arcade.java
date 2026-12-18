package net.stoppedwumm.blocktime;

import java.util.*;
import static net.stoppedwumm.blocktime.Handset.*;

/** Local minigames. Game time advances only while the phone is held. */
final class Arcade {
    private static final String[] GAMES={"Orchard","Night Drive","Pairs","Sky Relay","Glow Stack"};
    private static final int MINT=0xff46ebbf, PINK=0xffff517b, BLUE=0xff66adff;
    private final Random random=new Random();
    private final Arcade3D scene=new Arcade3D(random);
    private final int[] best=new int[GAMES.length];
    private final Deque<Integer> body=new ArrayDeque<>();
    private final List<Integer> cards=new ArrayList<>();
    private final boolean[] matched=new boolean[16];
    private final int[] road=new int[8];
    private int game=3, selection, score, clock, food, direction, next, lane, cursor, first, second;
    private boolean menu=true,paused,over,won;

    Activity activity() {
        if (menu || game>=3) return Activity.ARCADE;
        return switch (game) { case 0 -> Activity.ORCHARD; case 1 -> Activity.DRIVE; default -> Activity.PAIRS; };
    }

    void menu() { menu=true; selection=game; }

    private void start(int id) {
        game=id;
        menu=paused=over=won=false;
        selection=score=clock=cursor=0;
        switch(game) {
            case 3,4 -> scene.reset(game==3);
            case 0 -> {
                body.clear();
                body.addAll(List.of(89,88,87));
                next=direction=4;
                fruit();
            }
            case 1 -> { Arrays.fill(road,-1); lane=1; }
            case 2 -> {
                first=second=-1;
                Arrays.fill(matched,false);
                cards.clear();
                for(int i=0;i<16;i++) cards.add(i%8);
                Collections.shuffle(cards,random);
            }
        }
    }

    private void fruit() {
        if(body.size()==12*16) { won=over=true; return; }
        do { food=random.nextInt(12*16); } while(body.contains(food));
    }

    void tick() {
        if(menu || paused || over) return;
        if(game>=3) {
            scene.tick(System.nanoTime());
            syncScene();
            return;
        }
        clock++;
        if(game==0 && clock>=Math.max(2,6-score/5)) {
            clock=0;
            direction=next;
            int head=body.getFirst(), x=head%12, y=head/12;
            if(direction==1)y--; else if(direction==2)y++; else if(direction==3)x--; else x++;
            int pos=y*12+x;
            if(x<0 || y<0 || x>=12 || y>=16) { over=true; return; }
            if(pos!=food) body.removeLast();
            if(body.contains(pos)) { over=true; return; }
            body.addFirst(pos);
            if(pos==food) { score++; fruit(); }
        } else if(game==1 && clock>=Math.max(2,6-score/8)) {
            clock=0;
            if(road[7]!=-1)score++;
            System.arraycopy(road,0,road,1,7);
            road[0]=road[1]<0 ? random.nextInt(3) : -1;
            if(road[7]==lane) over=true;
        } else if(game==2 && second>=0 && clock>=14) first=second=-1;
        if(game!=2) best[game]=Math.max(best[game],score);
    }

    private void syncScene() {
        score=scene.score();
        best[game]=Math.max(best[game],score);
        over=scene.over();
    }

    boolean press(int key) {
        if(menu || paused || over) {
            if(menu && key==3) return true;
            if(key!=5) selection=Math.floorMod(selection+(key==1 || key==3?-1:1),menu?GAMES.length:2);
            else if(menu) start(selection);
            else if(selection==1) menu();
            else if(over) start(game);
            else paused=false;
            return false;
        }
        if(game>=3) {
            scene.advance(System.nanoTime());
            if(key==5) { paused=true; selection=0; scene.freeze(); }
            else scene.press(key);
            syncScene();
        } else if(game==2) {
            if(key==5 && cursor==16) { paused=true; selection=0; }
            else if(key==5 && second<0 && !matched[cursor] && cursor!=first) {
                if(first<0) first=cursor;
                else {
                    score++;
                    if(cards.get(first).equals(cards.get(cursor))) {
                        matched[first]=matched[cursor]=true;
                        first=-1;
                        won=true;
                        for(boolean hit:matched) won &= hit;
                        if(won) {
                            over=true;
                            if(best[2]==0 || score<best[2])best[2]=score;
                        }
                    } else { second=cursor; clock=0; }
                }
            } else if(key!=5) {
                if(cursor==16) cursor=key==1?12:0;
                else if(key<=2) {
                    cursor+=key==1?-4:4;
                    if(cursor<0 || cursor>=16) cursor=16;
                } else cursor=cursor/4*4+Math.floorMod(cursor%4+(key==3?-1:1),4);
            }
        } else if(key==5) { paused=true; selection=0; }
        else if(game==0) {
            if(key!=new int[]{0,2,1,4,3}[direction]) next=key;
        } else if(key>=3) {
            lane=Math.clamp(lane+(key==3?-1:1),0,2);
            if(road[7]==lane)over=true;
        }
        return false;
    }

    void draw(Handset h,Link l,String confirm) {
        h.frame(menu?"Arcade":GAMES[game],l);
        if(menu) {
            h.list(GAMES,selection,47);
            h.small(new String[]{"Eat the fruit","Dodge traffic","Match the tiles","3D  /  Fly through gates","3D  /  Time each drop"}[selection],61,182,MINT);
            h.label("Best  "+best[selection],61,195,WHITE);
            h.finish(confirm+" Play");
            return;
        }
        if(game>=3 && !paused && !over) {
            scene.advance(System.nanoTime());
            syncScene();
        }
        h.label((game==2?"Turns  ":"Score  ")+score,61,49,WHITE);
        if(paused || over) {
            h.label(won?"Cleared":paused?"Paused":"Game over",61,79,ORANGE);
            h.list(new String[]{over?"Play again":"Resume","Arcade"},selection,103);
            h.label("Best  "+best[game],61,179,MINT);
            h.finish(confirm+" Select");
            return;
        }
        if(game>=3) {
            scene.draw(h);
            h.finish(confirm+" Pause");
            return;
        }
        h.box(11,63,100,132,5,INK);
        if(game==0) {
            for(int p:body) h.box(13+p%12*8,65+p/12*8,7,7,2,p==body.getFirst()?WHITE:MINT);
            h.box(13+food%12*8,65+food/12*8,7,7,3,PINK);
        } else if(game==1) {
            for(int i=0;i<8;i++) {
                for(int x:new int[]{44,77}) h.box(x,66+i*16,1,8,0,0xff63748e);
                if(road[i]>=0) car(h,road[i],i,PINK);
            }
            car(h,lane,7,MINT);
        } else {
            for(int i=0;i<16;i++) {
                int x=14+i%4*24, y=67+i/4*26;
                boolean show=matched[i] || first==i || second==i;
                if(cursor==i)h.box(x-1,y-1,24,25,5,WHITE);
                h.box(x,y,22,23,4,matched[i]?MINT:show?BLUE:0xff414562);
                h.label(show?String.valueOf((char)('A'+cards.get(i))):"?",x+11,y+8,show?INK:WHITE);
            }
            h.label("Pause",61,179,cursor==16?ORANGE:WHITE);
        }
        h.finish(confirm+(game==2?" Flip":" Pause"));
    }

    private static void car(Handset h,int lane,int row,int color) {
        int x=22+33*lane,y=66+16*row;
        h.box(x,y,12,14,3,color);
        h.box(x+2,y+3,8,5,1,INK);
        h.box(x+2,y+11,8,1,0,WHITE);
    }
}
