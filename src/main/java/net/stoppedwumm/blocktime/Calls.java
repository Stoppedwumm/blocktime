package net.stoppedwumm.blocktime;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import static net.stoppedwumm.blocktime.Handset.*;

final class Calls {
    private static final String[] TONES={"Bell","Aurora","Arcade","Harp","Silent"};
    private static final int[][] NOTES={
        {0,4,7,12,-99,7,4,0}, {7,2,9,4,11,7}, {-5,0,3,7,3,0}, {0,7,4,9,7,4,0}, {}
    };
    private static final int GREEN=0xff22c768, RED=0xffea3552;
    private enum Menu { CALLS, PROFILE, EDIT, TONES, ONLINE, MIC }
    private Menu menu=Menu.CALLS;
    private int index, tone, clock, guard, refresh;
    private boolean custom;
    private String art=Portrait.BLANK, skin="", previous="", published="";
    private Portrait editor;
    private Path settings;
    private UUID account;
    private Link connected;
    private int playing=-1, step;
    private boolean repeat;

    private void save(Link link) {
        Properties p=new Properties();
        p.setProperty("ringtone",TONES[tone]);
        p.setProperty("art",art);
        p.setProperty("custom",Boolean.toString(custom));
        try { Link.save(settings,p); }
        catch (IOException e) { link.notice="Save failed"; }
        publish(link);
    }

    private void publish(Link link) {
        String picture=custom ? art : skin;
        if (link.callsV2 && !picture.isEmpty() && !picture.equals(published)) {
            link.publish(picture);
            published=picture;
        }
    }

    void tick(Link link,Path config,UUID player) {
        if (!player.equals(account)) {
            account=player;
            settings=config.resolve("blocktime-phone-"+player+".properties");
            Properties p=new Properties();
            try { p=Link.load(settings); } catch (IOException e) { link.notice="Read failed"; }
            tone=Math.max(0,Arrays.asList(TONES).indexOf(p.getProperty("ringtone")));
            art=p.getProperty("art",Portrait.BLANK);
            if (!art.startsWith("p") || !Portrait.valid(art)) art=Portrait.BLANK;
            custom=Boolean.parseBoolean(p.getProperty("custom"));
            refresh=0;
        }
        if (link!=connected) {
            connected=link;
            published=previous="";
            refresh=0;
        }
        if (--refresh<=0) { skin=CallPlatform.skin(); refresh=40; }
        publish(link);
        String state=link.state[0];
        if (!state.equals(previous)) {
            silence();
            if (state.equals("incoming")) play(tone,true);
            else if (state.equals("outgoing") && tone!=4) play(5,true);
            previous=state;
            guard=5;
            clock=0;
        }
        if (guard>0) guard--;
        clock++;
        if (playing<0) return;
        if (step%4==0) {
            int slot=step/4;
            if (playing==5) {
                if (slot==0 || slot==2) CallPlatform.note(3,-4);
            } else if (slot<NOTES[playing].length) {
                int note=NOTES[playing][slot];
                if (note!=-99) CallPlatform.note(playing,note);
            }
        }
        if (++step>=44) {
            CallPlatform.stop();
            if (repeat) step=0;
            else playing=-1;
        }
    }

    private void play(int number,boolean loop) {
        silence();
        playing=number==4 ? -1 : number;
        step=0;
        repeat=loop;
    }
    void silence() {
        if (playing>=0) CallPlatform.stop();
        playing=-1;
    }
    void close() {
        silence();
        previous=published="";
        connected=null;
    }

    void open() { show(Menu.CALLS); }
    private void show(Menu next) {
        menu=next;
        index=menu==Menu.TONES ? tone : 0;
    }
    private String[] rows(Link l) {
        return switch(menu) {
            case ONLINE -> l.state[2].isEmpty()?new String[]{"Nobody online"}:l.state[2].split(",");
            case TONES -> TONES;
            case PROFILE -> new String[]{"Use skin","Use pixel art","Edit pixel art"};
            default -> new String[]{"Call username","Online users","My profile","Ringtones",
                "Microphone",l.friendsOnly?"Friends only":"Everyone"};
        };
    }

    boolean press(int key,Link l) {
        l.notice="";
        if (menu==Menu.MIC) {
            if (l.microphones.press(key,l)) show(Menu.CALLS);
            return false;
        }
        if (menu==Menu.EDIT) {
            int action=editor.press(key);
            if (action!=0) {
                if (action==1) { art=editor.value(); custom=true; save(l); }
                show(Menu.PROFILE);
            }
            return false;
        }
        if (key==3) {
            if (menu==Menu.CALLS) return true;
            silence();
            show(Menu.CALLS);
            return false;
        }
        String[] choices=rows(l);
        if (key!=5) {
            index=Math.floorMod(index+(key==1?-1:1),choices.length);
            if (menu==Menu.TONES) play(index,false);
            return false;
        }
        index=Math.min(index,choices.length-1);
        switch(menu) {
            case CALLS -> {
                if (index==2) show(Menu.PROFILE);
                else if (index==3) { show(Menu.TONES); play(index,false); }
                else if (index==4) { l.microphones.refresh(l); show(Menu.MIC); }
                else if (!l.callsV2) l.notice=l.state[0].equals("offline")?"Offline":"Update relay";
                else if (index==0) PhoneTextBox.edit("Call username","",16,raw->{
                    String name=raw.strip();
                    if (Messages.valid(name)) l.command("call "+name);
                    else l.notice="Invalid name";
                });
                else if (index==1) show(Menu.ONLINE);
                else l.command("privacy "+(l.friendsOnly?"everyone":"friends"));
            }
            case ONLINE -> {
                if (Messages.valid(choices[index])) l.command("call "+choices[index]);
            }
            case TONES -> { tone=index; silence(); save(l); show(Menu.CALLS); }
            case PROFILE -> {
                if (index==2) { editor=new Portrait(art); show(Menu.EDIT); }
                else { custom=index==1; save(l); }
            }
            default -> {}
        }
        return false;
    }

    void draw(Handset h,Link l,String confirm) {
        if (menu==Menu.MIC) { l.microphones.draw(h,l,confirm); return; }
        if (menu==Menu.EDIT) { editor.editor(h,l); return; }
        h.frame(switch(menu) {
            case ONLINE -> "Online users";
            case PROFILE -> "My profile";
            case TONES -> "Ringtones";
            default -> "Calls";
        },l);
        if (menu==Menu.PROFILE) {
            Portrait.draw(h,custom?art:skin,"?",77,48);
            h.list(rows(l),index,111);
        } else h.list(rows(l),index,53);
        String hint=switch(menu) {
            case TONES -> "Set: "+TONES[tone];
            case PROFILE -> custom?"Pixel art":"Minecraft skin";
            case CALLS -> index==5?"Who can call me":"< Home";
            default -> "< Back";
        };
        h.small(l.notice.isEmpty()?hint:l.notice,61,193,WHITE);
        h.finish(confirm+(menu==Menu.TONES?" Save":" Select"));
    }

    boolean ready() { return guard==0; }
    void ringing(Handset h,Link link,String[] state,int selected,String confirm) {
        boolean incoming=state[0].equals("incoming");
        h.frame(switch(state[0]) {
            case "incoming" -> "Incoming call";
            case "confirming","waiting" -> "Connecting...";
            default -> "Calling...";
        },link);
        int pulse=clock%20;
        h.box(22-pulse/4,51-pulse/4,78+pulse/2,78+pulse/2,20,0x443bc9b5);
        Portrait.draw(h,link.picture,state[1],90,64);
        h.label(state[1],61,137,WHITE);
        h.small(incoming?"Wants to talk":state[0].equals("outgoing")?"Ringing...":"Answered",61,151,WHITE);
        if (incoming) {
            for (int i=0;i<2;i++) {
                int x=9+i*53;
                if (selected==i) h.box(x-2,168,51,32,12,WHITE);
                h.box(x,170,47,28,10,i==0?GREEN:RED);
                h.small(i==0?"Answer":"Decline",x+23,181,WHITE);
            }
        } else {
            h.box(21,170,80,28,10,RED);
            h.label("Cancel",61,180,WHITE);
        }
        h.finish(confirm+" Select");
    }
}
