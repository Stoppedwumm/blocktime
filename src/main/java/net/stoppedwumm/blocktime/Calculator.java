package net.stoppedwumm.blocktime;

import java.math.BigDecimal;
import static java.math.MathContext.DECIMAL64;
import static net.stoppedwumm.blocktime.Handset.*;

final class Calculator {
    private static final String[] KEYS={"AC","DEL","%","/","7","8","9","x","4","5","6","-","1","2","3","+","+/-","0",".","="};
    private int cursor=17;
    private String entry="0", op="";
    private BigDecimal left=BigDecimal.ZERO;
    private boolean fresh=true, percent;

    boolean press(int key) {
        if (key==3 && cursor%4==0) return true;
        if (key==5) input(KEYS[cursor]);
        else cursor=Math.floorMod(cursor+switch(key) {case 1 -> -4; case 2 -> 4; case 3 -> -1; default -> 1;},20);
        return false;
    }

    private String format(BigDecimal n) {
        if (Math.abs((long)n.scale())>999) throw new ArithmeticException();
        n=n.round(DECIMAL64).stripTrailingZeros();
        return n.toPlainString().length()<=16 ? n.toPlainString() : n.toString();
    }

    void input(String k) {
        if (k.equals("AC") || entry.equals("Error")) {
            entry="0"; op=""; fresh=true; percent=false;
            if (!Character.isDigit(k.charAt(0)) && !k.equals(".")) return;
        }
        if (Character.isDigit(k.charAt(0)) || k.equals(".")) {
            if (fresh || percent) entry="0";
            percent=false;
            fresh=false;
            if (entry.length()>=15 || k.equals(".") && entry.contains(".")) return;
            if (entry.equals("0") && !k.equals(".")) entry="";
            if (entry.equals("-0") && !k.equals(".")) entry="-";
            entry+=k;
            return;
        }
        if (k.equals("DEL")) {
            if (!fresh && !percent) entry=entry.length()==1 || entry.matches("-[0-9]") ? "0" : entry.substring(0,entry.length()-1);
            return;
        }
        try {
            BigDecimal n=new BigDecimal(entry);
            if (k.equals("+/-")) {
                if (fresh && !op.isEmpty()) { entry="-0"; fresh=false; }
                else entry=entry.startsWith("-") ? entry.substring(1) : "-"+entry;
                return;
            }
            if (k.equals("%")) { entry=format(n.movePointLeft(2)); fresh=op.isEmpty(); percent=true; return; }
            if (!fresh && !op.isEmpty()) {
                n=switch (op) {
                    case "+" -> left.add(n,DECIMAL64);
                    case "-" -> left.subtract(n,DECIMAL64);
                    case "x" -> left.multiply(n,DECIMAL64);
                    default -> left.divide(n,DECIMAL64);
                };
            }
            entry=format(n);
            left=n;
            percent=false;
            op=k.equals("=") ? "" : k;
            fresh=true;
        } catch (ArithmeticException e) { entry="Error"; op=""; fresh=true; }
    }

    void draw(Handset h, Link link, String confirm) {
        h.frame("Calculator",link);
        h.box(7,47,108,161,10,0xff101115);
        if (!op.isEmpty()) h.small(format(left)+" "+op,61,53,ORANGE);
        if (entry.length()>16) h.small(entry,61,70,WHITE);
        else h.label(entry,61,68,WHITE);
        for (int i=0;i<20;i++) {
            int x=22+i%4*26,y=94+i/4*24;
            if (i==cursor) h.box(x-12,y-12,25,24,10,WHITE);
            h.box(x-10,y-10,21,20,8,i%4==3 ? ORANGE : i<3 ? 0xffc7c8ce : 0xff37383e);
            h.label(KEYS[i],x,y-4,i<3 ? INK : WHITE);
        }
        h.finish("Left edge: Home");
    }
}
