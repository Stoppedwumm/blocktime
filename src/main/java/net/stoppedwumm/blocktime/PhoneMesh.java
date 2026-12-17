package net.stoppedwumm.blocktime;

import java.util.ArrayList;
import java.util.List;

/** Model space is measured in screen pixels. The glass faces +Z, the cameras face -Z. */
final class PhoneMesh {
    interface Sink { void vertex(float x, float y, float z, int color); }
    private record Point(float x, float y, float z) {}
    private record Face(Point a, Point b, Point c, Point d, int color) {}
    private static final List<Face> faces = new ArrayList<>();

    static {
        solid(0,0,122,244,19,-14,-1,0xffdd651f);
        solid(1,1,120,242,18,-2,0,0xffffa054);
        solid(2,2,118,240,17,0,.4f,0xff131318);
        solid(1,1,120,242,18,-15,-14,0xfff17a31);
        solid(6,7,110,75,15,-20,-15,0xffe96928);
        solid(12,89,98,143,12,-15.5f,-15,0xffed7029);
        for (int[] lens : new int[][]{{94,28},{94,61},{64,45}}) {
            disk(lens[0],lens[1],16,-25,-20,0xffffac6b);
            disk(lens[0],lens[1],14,-26,-25,0xff181b24);
            disk(lens[0],lens[1],10,-26.4f,-26,0xff35405e);
            disk(lens[0],lens[1],7,-26.8f,-26.4f,0xff080e1a);
            disk(lens[0]-3,lens[1]-3,2,-27,-26.8f,0xff90b7de);
        }
        disk(25,27,7,-21,-20,0xffffefd3);
        disk(25,62,7,-21,-20,0xff302930);
        for (int y : new int[]{43,72,99}) solid(-3,y,4,19,2,-11,-5,0xffffa767);
        solid(121,79,4,31,2,-11,-5,0xffffac61);
        solid(121,174,3,29,1,-11,-4,0xff8a3919);
    }

    private static void disk(float x, float y, float r, float back, float front, int color) {
        solid(x-r,y-r,2*r,2*r,r,back,front,color);
    }

    private static void solid(float x,float y,float w,float h,float r,float back,float front,int color) {
        var ring = new ArrayList<Point>();
        for (int corner=0;corner<4;corner++) {
            float cx = x + (corner<2 ? w-r : r);
            float cy = y + (corner==0 || corner==3 ? r : h-r);
            for (int step=0;step<=5;step++) {
                double angle = (corner-1 + step/5.0)*Math.PI/2;
                ring.add(new Point(cx+r*(float)Math.cos(angle),cy+r*(float)Math.sin(angle),front));
            }
        }
        Point center = new Point(x+w/2,y+h/2,front), rear = new Point(x+w/2,y+h/2,back);
        for (int i=0;i<ring.size();i++) {
            Point a=ring.get(i), b=ring.get((i+1)%ring.size());
            float dx=b.x-a.x, dy=b.y-a.y, len=(float)Math.hypot(dx,dy);
            if (len < .001f) continue;
            Point c=new Point(b.x,b.y,back), d=new Point(a.x,a.y,back);
            float shade=.68f+.23f*dx/len-.12f*dy/len;
            int edge=0xff000000 | ((int)(((color>>16)&255)*shade)<<16)
                | ((int)(((color>>8)&255)*shade)<<8) | (int)((color&255)*shade);
            faces.add(new Face(a,b,c,d,edge));
            faces.add(new Face(center,b,a,center,color));
            faces.add(new Face(rear,d,c,rear,color));
        }
    }

    static void render(Sink out) {
        for (Face f : faces) {
            emit(out,f.a,f.color);
            emit(out,f.b,f.color);
            emit(out,f.c,f.color);
            emit(out,f.d,f.color);
        }
    }
    private static void emit(Sink out, Point p, int color) { out.vertex(p.x,p.y,p.z,color); }
}
