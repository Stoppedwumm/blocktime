package net.stoppedwumm.blocktime;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import org.joml.Matrix3x2fStack;

final class Handset {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    static final int WHITE = 0xfffafaff, ORANGE = 0xffff843a, INK = 0xff111421;
    private static final int[] COLORS = {0xff20bd61,0xff347eff,0xff67657d,0xfff35078,0xff7357ef,0xffda7927,0xff38a4ae,0xfffefeff,0xff363841,0xfffc1637,0xff15151c,0xff25ba6a};
    record Label(String text, float x, float y, int color, float scale) {}
    final java.util.List<Label> labels = new java.util.ArrayList<>();
    final int[] pixels = new int[122*244];
    private final Matrix3x2fStack matrix = new Matrix3x2fStack(4);
    private Matrix3x2fStack pose() { return matrix; }

    void label(String text, int x, int y, int color) {
        labels.add(new Label(text, matrix.m00()*x+matrix.m20(), matrix.m11()*y+matrix.m21(),color,1));
    }
    void small(String text, int x, int y, int color) {
        labels.add(new Label(text,x,y,color,.72f));
    }
    private static int mix(int a, int b, int weight) {
        int rb = ((a & 0xff00ff)*(256-weight) + (b & 0xff00ff)*weight) >>> 8;
        int g = ((a & 0xff00)*(256-weight) + (b & 0xff00)*weight) >>> 8;
        return 0xff000000 | (rb & 0xff00ff) | (g & 0xff00);
    }
    private void fill(int x, int y, int x2, int y2, int color) {
        int x0=Math.max(0,Math.round(matrix.m00()*x+matrix.m20()));
        int y0=Math.max(0,Math.round(matrix.m11()*y+matrix.m21()));
        int endX=Math.min(122,Math.round(matrix.m00()*x2+matrix.m20()));
        int endY=Math.min(244,Math.round(matrix.m11()*y2+matrix.m21()));
        int alpha=color>>>24;
        for(int row=y0;row<endY;row++) for(int col=x0;col<endX;col++) {
            int idx=row*122+col;
            pixels[idx]=alpha==255 ? color : mix(pixels[idx],color,alpha);
        }
    }
    private void gradient(int x,int y,int x2,int y2,int a,int b) {
        for(int i=y;i<y2;i++) fill(x,i,x2,i+1,mix(a,b,256*(i-y)/(y2-y)));
    }

    final void box(int x, int y, int w, int h, int r, int color) {
        fill(x, y+r, x+w, y+h-r, color);
        for (int i=0; i<r; i++) {
            int dx = r - (int)Math.round(Math.sqrt(r*r - Math.pow(r-i-.5,2)));
            fill(x+dx,y+i,x+w-dx,y+i+1,color);
            fill(x+dx,y+h-i-1,x+w-dx,y+h-i,color);
        }
    }

    void frame(String title, Link link) {
        labels.clear();
        java.util.Arrays.fill(pixels,0);
        pose().pushMatrix();
        box(2,2,118,240,18,0xff050507);
        box(5,5,112,234,16,0xff17203a);
        gradient(5,27,117,218,0xff17203a,0xff733432);
        gradient(5,218,117,224,0xff733432,0xff17203a);
        label(CLOCK.format(LocalTime.now()),26,14,WHITE);
        box(44,11,35,12,6,0xff000000);
        box(69,15,4,4,2,link!=null && (link.state[0].equals("direct") || link.state[0].equals("room")) && !link.muted ? ORANGE : 0xff21304b);
        for (int i=0;i<4;i++) fill(85+i*3,21-2*(i+1),87+i*3,21, link!=null && link.state[0].equals("offline") ? 0xff697087 : WHITE);
        box(99,14,11,7,2,WHITE);
        label(title,61,34,WHITE);
    }

    void finish(String caption) {
        label(caption,61,215,WHITE);
        box(42,231,38,3,1,WHITE);
        pose().popMatrix();
    }

    // No local app, chat, photo, credential or browser data enters a remote texture.
    void publicView(Activity activity) {
        frame("Blocktime",null);
        int color=switch(activity) {
            case MESSAGES,TYPING,CALL,CALLS,RING -> 0xff20bd61;
            case VIDEO,MUSIC -> 0xffef2545;
            case CAMERA,SELFIE,GALLERY -> 0xff248fa1;
            case ARCADE,ORCHARD,DRIVE,PAIRS -> 0xffda7927;
            default -> 0xff6253d9;
        };
        box(10,49,102,152,11,INK);
        box(35,65,52,52,16,color);
        switch(activity) {
            case MESSAGES,TYPING -> {
                box(43,79,36,23,9,WHITE);
                for (int i=0;i<3;i++) box(50+i*9,88,5,5,2,color);
            }
            case CAMERA,SELFIE,GALLERY -> {
                box(42,78,38,26,6,WHITE);
                box(50,80,22,22,11,INK);
                box(55,85,12,12,6,color);
            }
            case VIDEO,MUSIC -> {
                for (int i=0;i<19;i++) box(54+i,73+i,1,37-2*i,0,WHITE);
            }
            default -> {
                for (int i=0;i<4;i++) box(46+i%2*17,76+i/2*17,13,13,4,WHITE);
            }
        }
        label(activity.label,61,132,WHITE);
        for(int i=0;i<3;i++) box(24,156+10*i,74-i*11,5,2,i==0?color:0xff414557);
        finish("Blocktime");
    }

    void unread(int count) {
        box(100,155,15,14,7,0xffea2448);
        small(count>9 ? "9+" : ""+count,107,159,WHITE);
    }

    void editor(String title,String value,int cursor,int limit,Link link) {
        frame(title,link);
        box(7,48,108,130,9,0xff101728);
        String marked=value.substring(0,cursor)+"|"+value.substring(cursor);
        int[] chars=marked.codePoints().toArray();
        int columnCount=15, line=value.codePointCount(0,cursor)/columnCount;
        int start=Math.max(0,line-8)*columnCount;
        for (int i=start; i<Math.min(chars.length,start+9*columnCount); i+=columnCount) {
            small(new String(chars,i,Math.min(columnCount,chars.length-i)),61,
                56+13*((i-start)/columnCount),WHITE);
        }
        small(value.length()+" / "+limit,61,186,WHITE);
        small("Enter: confirm",61,199,WHITE);
        finish("Esc: cancel");
    }

    void list(String[] items, int selected, int top) {
        int pick = Math.min(selected,items.length-1);
        int start = Math.max(0,pick-4);
        for (int i=start; i<Math.min(items.length,start+5); i++) {
            int y = top + (i-start)*26;
            box(10,y,102,22,7,i==pick ? WHITE : 0x99141928);
            label(items[i].replace(":", " / "),61,y+7,i==pick ? INK : WHITE);
        }
    }

    void draw(String page, String[] items, int selected, String[] state, Link link, String confirm) {
        frame(page.equals("Home") ? "Blocktime" : Phone.camera ? Phone.selfie ? "Front lens" : "Rear lens" : page,link);
        if (page.equals("Home")) {
            for (int i=0;i<items.length;i++) {
                int x = 26+35*(i%3), y = 58+38*(i/3);
                var m = pose();
                m.pushMatrix();
                m.translate(x,y);
                m.scale(.59f,.59f);
                m.translate(-x,-y);
                box(x-18,y-15,37,36,10,0x99000000);
                if (selected == i) box(x-21,y-21,42,42,13,WHITE);
                box(x-18,y-18,36,36,10,COLORS[i]);
                box(x-13,y-17,26,2,1,0x55ffffff);
                if (i<2) {
                    if (i==0) {
                        for(int j=0;j<14;j++) box(x-9+j,y-9+j,5,5,2,WHITE);
                        box(x-10,y-10,9,7,3,WHITE);
                        box(x+3,y+1,7,9,3,WHITE);
                    } else for (int a : new int[]{-6,6}) {
                        box(x+a-4,y-8,8,8,4,WHITE);
                        box(x+a-5,y+2,10,7,3,WHITE);
                    }
                } else if (i<4) {
                    box(x-11,y-7,22,16,4,WHITE);
                    box(x-6,y-10,10,5,2,WHITE);
                    box(x-6,y-5,12,12,6,INK);
                    box(x-3,y-2,6,6,3,i==2 ? 0xff82bfff : ORANGE);
                } else if (i==4) {
                    box(x-6,y-11,12,12,6,WHITE);
                    box(x-11,y+3,22,9,4,WHITE);
                    var book = link.book;
                    if (book != null && !book.inbox().isEmpty()) {
                        box(x+8,y-22,17,17,8,0xffec2642);
                        label(book.inbox().size()>9 ? "9+" : ""+book.inbox().size(),x+16,y-17,WHITE);
                    }
                } else if (i==5) {
                    box(x-13,y-8,26,17,6,WHITE);
                    box(x-10,y-1,9,3,1,INK);
                    box(x-7,y-4,3,9,1,INK);
                    box(x+3,y,4,4,2,0xffeb4367);
                    box(x+7,y-4,4,4,2,0xff2762ad);
                } else if (i==6) {
                    box(x-12,y-10,24,20,4,WHITE);
                    box(x-10,y-8,20,16,2,0xff338cdb);
                    box(x+2,y-7,6,6,3,0xffffda62);
                    for (int j=0;j<9;j++) box(x-4-j,y-1+j,2*j+1,1,0,0xff65d18a);
                } else if (i==7) {
                    for (int j=0;j<10;j++) box(x+1+j,y+1+j,4,4,2,0xff4285f4);
                    box(x-12,y-12,20,20,10,0xff4285f4);
                    box(x-9,y-9,14,14,7,WHITE);
                    box(x-10,y-11,7,4,2,0xffea4335);
                    box(x-12,y-4,4,6,2,0xfffbbc04);
                    box(x-8,y+3,8,4,2,0xff34a853);
                } else if (i==8) {
                    box(x-10,y-12,20,6,2,WHITE);
                    for (int j=0;j<9;j++) box(x-10+j%3*7,y-3+j/3*6,5,4,1,j%3==2 ? ORANGE : WHITE);
                } else if (i==11) {
                    box(x-13,y-10,26,19,8,WHITE);
                    for (int j=0;j<6;j++) box(x-9,y+7+j,8-j,1,0,WHITE);
                    for (int j=-1;j<=1;j++) box(x+j*6-2,y-2,4,4,2,COLORS[i]);
                } else {
                    if (i==10) {
                        box(x-14,y-14,28,28,14,COLORS[9]);
                        box(x-11,y-11,22,22,11,INK);
                    }
                    for (int j=0;j<10;j++) box(x-4+j,y-9+j,1,19-j*2,0,WHITE);
                }
                m.popMatrix();
                small(items[i],x,y+14,WHITE);
            }
            label(!link.notice.isEmpty() ? link.notice : state[0].equals("idle") ? "Connected" : "Offline",61,199,WHITE);
        } else {
            if (page.equals("Call")) {
                label(state[1],61,58,WHITE);
                label(switch(state[0]) {
                    case "incoming" -> "Incoming";
                    case "outgoing" -> "Ringing...";
                    default -> link.muted ? "Muted" : "Mic live";
                },61,74,ORANGE);
            }
            list(items,selected,page.equals("Call") ? 100 : 60);
            if (!page.equals("Call")) label(link.notice.isEmpty() ? "<  Home" : link.notice,61,195,WHITE);
        }
        finish(confirm+"  Select");
    }
}
