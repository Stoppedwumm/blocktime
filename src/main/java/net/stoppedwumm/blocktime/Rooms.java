package net.stoppedwumm.blocktime;

import java.util.*;

final class Rooms {
    private static final String[] MODES = {"public","server","friends","private"};
    private static final String[] NAMES = {"Public","Only this server","Friends","Private"};
    private static final String KEYS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-";
    private record Row(String label,String action) {}
    private record Room(String name,String count,String mode,String owner,String id,boolean mine) {
        String access() {
            int n=Arrays.asList(MODES).indexOf(mode);
            return n<0 ? "Legacy" : NAMES[n];
        }
    }

    private String screen, name="", editTarget;
    private Room selected;
    private int index, level, volumeRow;
    private List<Row> rows=List.of();

    void open(String screen) {
        this.screen=screen;
        index=0;
        rows=List.of();
    }

    private static List<Room> parse(String data) {
        var rooms=new ArrayList<Room>();
        for (String row:data.split(",")) {
            String[] f=row.split(":");
            if(f.length==6) rooms.add(new Room(f[0],f[1],f[2],f[3],f[4],f[5].equals("1")));
            else if(f.length==2) rooms.add(new Room(f[0],f[1],"legacy","","",false));
        }
        return rooms;
    }

    void draw(Handset h,Link l,String confirm) {
        var state=l.state;
        var mix=l.mix;
        var rooms=parse(state[3]);
        Room current=rooms.stream().filter(r->r.name.equals(state[1])).findFirst().orElse(null);
        var choices=new ArrayList<Row>();
        String title=screen, footer="< Back";
        switch(screen) {
            case "Name" -> {
                h.frame("Room name",l);
                h.label(name.isEmpty()?"Type a name":name,61,51,Handset.ORANGE);
                for (int i=0;i<42;i++) {
                    int x=18+17*(i%6), y=68+17*(i/6);
                    boolean active=i==index;
                    h.box(x-7,y,15,15,3,active?Handset.WHITE:Handset.INK);
                    String text=i<38 ? KEYS.substring(i,i+1) : new String[]{"..","<","OK","X"}[i-38];
                    h.label(text,x,y+4,active?Handset.INK:Handset.WHITE);
                }
                h.label(index<38 ? name.length()+" / 14" : List.of("Space","Delete","Next","Cancel").get(index-38),61,195,Handset.WHITE);
                h.finish(confirm+" Select");
                return;
            }
            case "Level" -> {
                h.frame(editTarget,l);
                h.label(level+"%",61,85,Handset.WHITE);
                h.box(11,110,100,10,5,Handset.INK);
                if(level>0) h.box(11,110,level/2,10,2,Handset.ORANGE);
                h.label("Up / down  10%",61,142,Handset.WHITE);
                h.label("Left  Cancel",61,168,Handset.WHITE);
                h.finish(confirm+" Save");
                return;
            }
            case "Rooms" -> {
                if(state[0].equals("idle")) {
                    choices.add(new Row("+ Create room","create"));
                    for (Room r:rooms) choices.add(new Row(r.name+" ("+r.count+")",r.id));
                    if(index>0 && index<=rooms.size()) footer=rooms.get(index-1).access();
                } else footer="Offline";
            }
            case "Join" -> {
                title=selected.name;
                choices.add(new Row("Join room","join"));
                choices.add(new Row("Back","back"));
                footer=selected.access();
            }
            case "Access","New room" -> {
                for (int i=0;i<MODES.length;i++)
                    if (i!=1 || l.sameServer) choices.add(new Row(NAMES[i],MODES[i]));
                footer=screen.equals("New room") ? name : "Applies now";
            }
            case "Live" -> {
                title=state[1];
                choices.add(new Row(l.muted?"Unmute":"Mute","mute"));
                choices.add(new Row("Volume","Volume"));
                if(current!=null && current.mine) {
                    choices.add(new Row("Manage room","Manage"));
                }
                choices.add(new Row("Hang up","leave"));
                footer=current==null ? "Direct call" : current.access()+" / "+current.count;
            }
            case "Manage" -> {
                choices.add(new Row("Change access","Access"));
                if(current!=null && current.mode.equals("private")) {
                    choices.add(new Row("Invite online","Online"));
                    choices.add(new Row("Invite friend","Friends"));
                    choices.add(new Row("Revoke invite","Revoke"));
                }
                choices.add(new Row("Delete room","Delete?"));
            }
            case "Delete?" -> {
                choices.add(new Row("Keep room","Manage"));
                choices.add(new Row("Delete for all","delete"));
            }
            case "Online" -> {
                for (String player:mix[3].split(",")) if(!player.isEmpty())
                    choices.add(new Row(player,"invite "+player));
            }
            case "Friends" -> {
                var book=l.book;
                if(book!=null) for (var friend:book.friends())
                    if (!mix[2].contains(friend.code()+":"))
                        choices.add(new Row(friend.name(),"invitecode "+friend.code()));
            }
            case "Revoke" -> {
                for (String player:mix[2].split(",")) if(player.contains(":")) {
                    String[] f=player.split(":");
                    choices.add(new Row(f[1],"revoke "+f[0]));
                }
            }
            case "Volume" -> {
                choices.add(new Row("Mic "+l.mic+"%","mic:"+l.mic));
                choices.add(new Row("Playback "+l.playbackGain+"%","playback:"+l.playbackGain));
                for (String player:mix[1].split(",")) if(player.contains(":"))
                    choices.add(new Row(player.replace(":"," ")+"%",player));
            }
        }
        rows=choices;
        index=Math.min(index,Math.max(0,rows.size()-1));
        String[] labels=choices.isEmpty()?new String[]{"Empty"}:choices.stream().map(Row::label).toArray(String[]::new);
        h.frame(title,l);
        h.list(labels,index,60);
        if(screen.equals("Join")) h.label(selected.owner,61,160,Handset.WHITE);
        h.label(l.notice.isEmpty()?footer:l.notice,61,195,Handset.WHITE);
        h.finish(confirm+" Select");
    }

    boolean press(int key,Link l) {
        l.notice="";
        if(screen.equals("Name")) {
            if(key!=5) index=Math.floorMod(index+new int[]{0,-6,6,-1,1}[key],42);
            else if(index==41) open("Rooms");
            else if(index==40 && !name.isBlank()) { name=name.strip(); open("New room"); }
            else if(index==39 && !name.isEmpty()) name=name.substring(0,name.length()-1);
            else if(index<39 && name.length()<14 && (!name.isEmpty() || index<36))
                name+=index==38 ? ' ' : KEYS.charAt(index);
            return false;
        }
        if(screen.equals("Level")) {
            if(key==5) {
                if(volumeRow<2) l.volume(volumeRow==0,level);
                else l.command("gain "+editTarget+" "+level);
                open("Volume");
            } else if(key==3) open("Volume");
            else level=Math.clamp(level+(key==2?-10:10),0,200);
            return false;
        }
        if(key==3) {
            if(screen.equals("Rooms")) return true;
            open(switch(screen) {
                case "Join" -> "Rooms";
                case "New room" -> "Name";
                case "Manage","Volume","Live" -> "Live";
                default -> "Manage";
            });
            return false;
        }
        if(rows.isEmpty()) return false;
        if(key!=5) { index=Math.floorMod(index+(key==1?-1:1),rows.size()); return false; }
        Row row=rows.get(index);
        String action=row.action;
        switch(screen) {
            case "Rooms" -> {
                if(action.equals("create")) { name=""; open("Name"); }
                else for(Room r:parse(l.state[3])) if(r.id.equals(action) && row.label.startsWith(r.name+" (")) {
                    selected=r; open("Join"); break;
                }
            }
            case "Join" -> {
                if(action.equals("back")) open("Rooms");
                else l.command("join "+(selected.id.isEmpty()?"":selected.id+" ")+selected.name);
            }
            case "New room" -> l.command("create "+action+" "+name);
            case "Access" -> { l.command("mode "+action); open("Live"); }
            case "Online","Friends","Revoke" -> { l.command(action); open("Manage"); }
            case "Volume" -> {
                String[] pair=action.split(":");
                volumeRow=index;
                editTarget=index==0?"Microphone":index==1?"Playback":pair[0];
                level=Integer.parseInt(pair[1]);
                open("Level");
            }
            default -> {
                if(action.equals("mute")) l.muted=!l.muted;
                else if(action.equals("leave") || action.equals("delete")) l.command(action);
                else open(action);
            }
        }
        return false;
    }
}
