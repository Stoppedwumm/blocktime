package net.stoppedwumm.blocktime;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Random;
import static java.lang.Math.*;

/** Local perspective renderer. World Y points up and the camera looks along +Z. */
final class Arcade3D {
    private static final int LEFT=7, RIGHT=114, TOP=59, BOTTOM=201;
    private static final double STEP=1.0/120;
    private final double[] depth=new double[122*244];
    private final Random rng;
    private int[] pixels;
    private long time, pulse;
    private double remainder, age, flash;
    private boolean flying, hit, over;
    private int score;

    Arcade3D(Random rng) { this.rng=rng; }
    int score() { return score; }
    boolean over() { return over; }
    void reset(boolean flight) {
        flying=flight;
        score=0;
        age=flash=0;
        over=false;
        lives=3;
        x=y=bank=0;
        aimX=aimY=0;
        distance=0;
        gates.clear();
        gates.add(new Gate(16, 0, 0));
        for (int i=0;i<4;i++) addGate();
        tower.clear();
        for (int i=-10;i<=0;i++) tower.add(new Block(0,0,5,5,i));
        phase=-PI/2;
        lift=0;
        fragment=null;
        freeze();
    }

    void freeze() { time=pulse=0; remainder=0; }
    void tick(long now) {
        if (pulse==0 || now-pulse>150_000_000L) time=now;
        pulse=now;
        advance(now);
    }
    // Render frames fill in the intervals between game ticks. Never catch up a hidden screen.
    void advance(long now) {
        if (pulse==0 || now-pulse>100_000_000L || now<=time || over) return;
        remainder+=(now-time)*1e-9;
        time=now;
        while (remainder>=STEP && !over) {
            age+=STEP;
            flash=max(0,flash-STEP);
            if (flying) fly();
            else {
                phase+=STEP*min(3.4,1.35+score*.055);
                lift+=(score-lift)*.095;
                fall+=STEP;
            }
            remainder-=STEP;
        }
    }

    void press(int key) {
        if (over) return;
        if (flying) {
            if (key==1 || key==2) aimY=clamp(aimY+(key==1?1:-1),-1,1);
            if (key==3 || key==4) aimX=clamp(aimX+(key==4?1:-1),-1,1);
        } else if (key==2) drop();
    }

    private record Gate(double at, int column, int row) {}
    private final ArrayDeque<Gate> gates=new ArrayDeque<>();
    private int aimX, aimY, lives;
    private double x,y,bank,distance;

    private void addGate() {
        Gate last=gates.getLast();
        int a,b;
        do {
            a=rng.nextInt(3)-1;
            b=rng.nextInt(3)-1;
        } while (abs(last.column-a)+abs(last.row-b)>2 || (a==last.column && b==last.row));
        gates.add(new Gate(last.at+15,a,b));
    }
    private void fly() {
        distance+=STEP*min(17,8+score*.32);
        double dx=aimX*2-x;
        bank+=(-dx*.32-bank)*.13;
        x+=dx*.087;
        y+=(aimY*2-y)*.087;
        Gate gate=gates.getFirst();
        if (distance>=gate.at) {
            hit=abs(x-2*gate.column)<1.02 && abs(y-2*gate.row)<1.02;
            if (hit) score++;
            else over=--lives==0;
            flash=.3;
            gates.removeFirst();
            addGate();
        }
    }

    private record Block(double x,double z,double w,double d,int level) {}
    private final ArrayDeque<Block> tower=new ArrayDeque<>();
    private double phase,lift,fall;
    private Block fragment;

    private Block moving() {
        Block top=tower.getLast();
        double shift=5.3*sin(phase);
        return new Block(top.x+(score%2==0?shift:0),top.z+(score%2==1?shift:0),top.w,top.d,score+1);
    }
    private void drop() {
        Block a=tower.getLast(), b=moving();
        double dx=b.x-a.x, dz=b.z-a.z;
        if (abs(dx)>=a.w || abs(dz)>=a.d) { over=true; return; }
        hit=abs(dx)+abs(dz)<.18;
        if (hit) dx=dz=0;
        fragment=hit ? null : new Block(b.x+signum(dx)*(a.w-abs(dx))/2,
            b.z+signum(dz)*(a.d-abs(dz))/2,dx==0?a.w:abs(dx),dz==0?a.d:abs(dz),score+1);
        tower.add(new Block(a.x+dx/2,a.z+dz/2,a.w-abs(dx),a.d-abs(dz),++score));
        if (tower.size()>14) tower.removeFirst();
        phase=(score%4<2?-1:1)*PI/2;
        flash=.32;
        fall=0;
    }

    private record Point(double x,double y,double z) {}
    private double centerY,cosYaw,sinYaw;
    private Point project(double a,double b,double c) {
        double px,py,pz;
        if (flying) {
            px=a-.55*x;
            py=b-.55*y-1.6;
            pz=c+4;
        } else {
            double far=c*cosYaw+a*sinYaw;
            px=a*cosYaw-c*sinYaw;
            py=b*.8+far*.6;
            pz=19+far*.8-b*.6;
        }
        double scale=(flying?85:177)/pz;
        return new Point(61+scale*px,centerY-scale*py,1/pz);
    }

    // Screen-space barycentric interpolation of inverse depth handles overlapping faces.
    private void tri(Point a,Point b,Point c,int color) {
        double ux=b.x-a.x, uy=b.y-a.y, vx=c.x-a.x, vy=c.y-a.y;
        double det=ux*vy-uy*vx;
        if (abs(det)<.001) return;
        int x0=max(LEFT,(int)ceil(min(a.x,min(b.x,c.x))));
        int x1=min(RIGHT,(int)floor(max(a.x,max(b.x,c.x))));
        int y0=max(TOP,(int)ceil(min(a.y,min(b.y,c.y))));
        int y1=min(BOTTOM,(int)floor(max(a.y,max(b.y,c.y))));
        if (x1<x0 || y1<y0) return;
        double du=vy/det,dv=-uy/det;
        for(int j=y0;j<=y1;j++) {
            double u=((x0-a.x)*vy-(j-a.y)*vx)/det;
            double v=((j-a.y)*ux-(x0-a.x)*uy)/det;
            int idx=j*122+x0;
            for(int i=x0;i<=x1;i++,idx++,u+=du,v+=dv) {
                if(u<-.00001 || v<-.00001 || u+v>1.00001) continue;
                double z=a.z+u*(b.z-a.z)+v*(c.z-a.z);
                if(z>depth[idx]) { depth[idx]=z; pixels[idx]=color; }
            }
        }
    }
    private void quad(Point a,Point b,Point c,Point d,int color) {
        tri(a,b,c,color);
        tri(a,c,d,color);
    }
    private static int shade(int rgb,int n) {
        return 0xff000000 | (((rgb>>16)&255)*n/100)<<16 | (((rgb>>8)&255)*n/100)<<8 | (rgb&255)*n/100;
    }
    private void box(double a,double b,double c,double w,double h,double d,int color) {
        double l=a-w/2,r=a+w/2,t=b+h/2,k=b-h/2,f=c-d/2,g=c+d/2;
        Point lt=project(l,t,f),rt=project(r,t,f),lb=project(l,k,f),rb=project(r,k,f);
        Point ul=project(l,t,g),ur=project(r,t,g),dl=project(l,k,g),dr=project(r,k,g);
        quad(lt,rt,rb,lb,shade(color,83));
        quad(lt,ul,dl,lb,shade(color,60));
        quad(rt,ur,dr,rb,shade(color,65));
        quad(lt,rt,ur,ul,color);
        if(flying) quad(lb,rb,dr,dl,shade(color,48));
    }
    private void sky(int top,int bottom) {
        for(int j=TOP;j<=BOTTOM;j++) {
            int n=(j-TOP)*100/(BOTTOM-TOP);
            int color=shade(top,100-n)+(shade(bottom,n)&0xffffff);
            Arrays.fill(pixels,j*122+LEFT,j*122+RIGHT+1,color);
        }
    }
    private Point wing(double right,double up,double forward) {
        return project(x+right*cos(bank)-up*sin(bank),y+right*sin(bank)+up*cos(bank),forward);
    }
    private void flight(Handset h) {
        centerY=109;
        sky(0xff4856cf,0xffffad83);
        for(int i=-14;i<=14;i++) {
            int w=(int)sqrt(196-i*i);
            if(i<4 || i%3!=0) h.box(84-w,82+i,2*w+1,1,0,0xffffebaa);
        }
        for(int i=LEFT;i<=RIGHT;i++) {
            int ridge=(int)(105+6*sin(i*.14+x*.2)+3*cos(i*.35));
            h.box(i,ridge,1,116-ridge,0,0xff8167bf);
            h.box(i,116,1,86,0,0xff3775bc);
        }
        for(int j=0;j<20;j++) {
            double z=2*j-distance%2;
            Point a=project(-24,-4,z), b=project(24,-4,z);
            quad(a,b,project(24,-4,z+.08),project(-24,-4,z+.08),0xff69c8d3);
        }
        for(int j=-7;j<=7;j++) {
            quad(project(j*2,-4,-1),project(j*2+.055,-4,-1),project(j*2+.055,-4,40),project(j*2,-4,40),0xff589ad1);
        }
        for(int j=0;j<10;j++) {
            double z=(j*5-distance%50+50)%50;
            double side=(j%2==0?1:-1)*(6+sin(j*3));
            double ht=5+3*sin(j*4);
            box(side,ht/2-4,z,2,ht,2,0xff5b51ad);
            box(side,ht-4,z,2.1,.22,2.1,0xffff91bb);
        }
        for(Gate gate:gates) {
            double z=gate.at-distance, gx=gate.column*2, gy=gate.row*2;
            int color=gate==gates.getFirst()?0xff72ffdb:0xffffcd70;
            for(int sign=-1;sign<=1;sign+=2) {
                box(gx+sign*1.14,gy,z,.19,2.46,.3,color);
                box(gx,gy+sign*1.14,z,2.15,.19,.3,color);
            }
        }
        Point nose=wing(0,0,1.25),tail=wing(0,.1,-.38),cockpit=wing(0,.39,.33);
        for(int sign=-1;sign<=1;sign+=2) {
            Point tip=wing(sign*1.03,0,-.55),root=wing(sign*.22,0,-.42);
            tri(nose,tip,tail,sign==1?0xffcadcf7:0xffffffff);
            tri(tip,root,wing(sign*.95,.18,-.64),0xffff5364);
            tri(nose,root,cockpit,sign==1?0xff284581:0xff68eaff);
            tri(root,cockpit,tail,0xffff7654);
            tri(root,tail,wing(sign*.16,-.02,-.88-.12*sin(age*34)),0xffffea88);
        }
        for(int n=0;n<3;n++) h.box(11+9*n,64,7,4,1,n<lives?0xffff5d81:0xff302650);
        Gate target=gates.getFirst();
        h.box(90,176,21,21,4,0xff152446);
        for(int i=-1;i<=1;i++) for(int j=-1;j<=1;j++) {
            boolean goal=target.column==i && target.row==j;
            h.box(98+i*6,184-j*6,5,5,1,goal?0xff72ffdb:0xff385580);
        }
        h.box(99+aimX*6,185-aimY*6,3,3,1,0xffff5746);
        if(flash>0) h.small(hit?"+1":"Miss",61,76,hit?0xffaffff1:0xffffbcbb);
    }

    private static final int[] PALETTE={0xff49efda,0xff4bc4fe,0xff928aff,0xffdf83ff,0xffff749b,0xffffac65,0xffffe989,0xff99ee99};
    private void slab(Block b,double dy) {
        int col=PALETTE[floorMod(b.level,PALETTE.length)];
        box(b.x,(b.level-lift)*.82+dy,b.z,b.w,.82,b.d,col);
    }
    private void stack(Handset h) {
        centerY=117;
        double angle=.78+.12*sin(age*.5);
        cosYaw=cos(angle);
        sinYaw=sin(angle);
        sky(0xff130f3b,0xff9d4687);
        for(int i=0;i<52;i++) {
            int color=sin(age*2+i)>.5?0xffffdcfd:0xffaf87ca;
            h.box(9+i*31%104,62+i*i*7%101,1,1,0,color);
        }
        h.box(78,73,23,23,11,0xffffd6a5);
        h.box(74,70,21,21,10,0xff322051);
        for(int i=0;i<12;i++) {
            int height=20+(i*37)%42;
            h.box(7+i*9,202-height,9,height,0,0xff312551);
            for(int j=0;j<height-6;j+=7)
                h.box(9+i*9,205-height+j,3,2,0,0xff855b97);
        }
        for(Block b:tower) slab(b,0);
        if(fragment!=null && fall<.7) slab(fragment,-25*fall*fall);
        slab(moving(),.15);
        if(hit && flash>0) h.small("Perfect",61,72,0xff87ffe5);
    }

    void draw(Handset h) {
        pixels=h.pixels;
        Arrays.fill(depth,0);
        if(flying) flight(h); else stack(h);
        h.small(flying?"Arrows  Steer":"Down  Drop",61,204,Handset.WHITE);
    }
}
