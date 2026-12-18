package net.stoppedwumm.blocktime;

import java.util.*;
import javax.sound.sampled.*;

/** Capture device IDs stay local. Opening the picker never starts capture. */
final class Microphones {
    record Device(String id, String label, Mixer.Info info) {}
    private static final Device DEFAULT = new Device("", "System default", null);
    private static final AudioFormat[] FORMATS = {
        format(16000,1), format(48000,1), format(44100,1),
        format(48000,2), format(44100,2), format(16000,2)
    };
    private static AudioFormat format(int hz,int channels) {
        return new AudioFormat(hz,16,channels,true,false);
    }

    static List<Device> devices() {
        var devices=new ArrayList<Device>();
        devices.add(DEFAULT);
        var counts=new HashMap<String,Integer>();
        for (Mixer.Info info:AudioSystem.getMixerInfo()) {
            try {
                Mixer mixer=AudioSystem.getMixer(info);
                boolean supported=false;
                for (AudioFormat format:FORMATS)
                    if (mixer.isLineSupported(new DataLine.Info(TargetDataLine.class,format))) {
                        supported=true;
                        break;
                    }
                if (!supported) continue;
                String base=info.getName()+"|"+info.getVendor()+"|"+info.getDescription();
                int n=counts.merge(base,1,Integer::sum);
                devices.add(new Device(base+"|"+n,info.getName()+(n==1?"":" #"+n),info));
            } catch (IllegalArgumentException | SecurityException ignored) {
                // A device may have disappeared while enumerating.
            }
        }
        return devices;
    }

    static TargetDataLine open(String id) throws LineUnavailableException {
        Mixer mixer=null;
        if (!id.isEmpty()) {
            Device chosen=devices().stream().filter(d->d.id.equals(id)).findFirst()
                .orElseThrow(()->new LineUnavailableException("Selected microphone unavailable"));
            mixer=AudioSystem.getMixer(chosen.info);
        }
        for (AudioFormat format:FORMATS) {
            TargetDataLine line=null;
            try {
                line=mixer==null ? AudioSystem.getTargetDataLine(format) :
                    (TargetDataLine)mixer.getLine(new DataLine.Info(TargetDataLine.class,format));
                line.open(format,(int)format.getSampleRate()/10*format.getFrameSize());
                return line;
            } catch (IllegalArgumentException | LineUnavailableException e) {
                if (line!=null) line.close();
            }
        }
        throw new LineUnavailableException("No compatible capture format");
    }

    // Exactly 20 ms per buffer, so even 44.1 kHz has an integral input frame count.
    // Weight fractional boundary samples and average the two channels for stereo.
    static byte[] mono(byte[] raw,int channels) {
        if (raw.length==640 && channels==1) return raw;
        int samples=raw.length/(2*channels);
        byte[] pcm=new byte[640];
        int remaining=samples, sum=0, pos=0;
        for (int i=0;i<raw.length;i+=channels*2) {
            int value=(raw[i]&255)|(raw[i+1]<<8);
            if (channels==2) value=(value+((raw[i+2]&255)|(raw[i+3]<<8)))/2;
            int weight=Math.min(remaining,320);
            sum+=weight*value;
            remaining-=weight;
            if (remaining==0) {
                int sample=sum/samples;
                pcm[pos++]=(byte)sample;
                pcm[pos++]=(byte)(sample>>8);
                sum=(320-weight)*value;
                remaining=samples-(320-weight);
            }
        }
        return pcm;
    }

    private List<Device> options=List.of(DEFAULT);
    private int index;
    private long since;
    void refresh(Link link) {
        options=devices();
        index=0;
        for(int i=0;i<options.size();i++) if(options.get(i).id.equals(link.micId)) index=i;
        since=System.nanoTime();
    }
    boolean press(int key,Link link) {
        if(key==3) return true;
        if(key==5) {
            link.chooseMic(options.get(index).id);
            return true;
        }
        index=Math.floorMod(index+(key==1?-1:1),options.size());
        since=System.nanoTime();
        return false;
    }
    void draw(Handset h,Link link,String confirm) {
        h.frame("Microphone",link);
        String[] names=new String[options.size()];
        for (int i=0;i<names.length;i++) {
            Device d=options.get(i);
            String label=d.label;
            if (i==index && label.length()>14) {
                int step=(int)((System.nanoTime()-since)/240_000_000L);
                int start=Math.clamp(step%(label.length()-6)-4,0,label.length()-14);
                label=label.substring(start);
            }
            names[i]=(d.id.equals(link.micId)?"* ":"")+label;
        }
        h.list(names,index,51);
        h.small((index+1)+" / "+names.length+"   * Selected",61,183,Handset.WHITE);
        h.small("Left  Back",61,196,Handset.WHITE);
        h.finish(confirm+" Use");
    }
}
