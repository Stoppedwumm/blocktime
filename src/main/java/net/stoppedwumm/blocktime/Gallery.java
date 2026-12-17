package net.stoppedwumm.blocktime;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import static net.stoppedwumm.blocktime.Handset.*;

final class Gallery {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("Blocktime photos").factory());
    private record Photo(Path file, long modified) {}
    private static final class Album {
        volatile List<Photo> files;
        volatile BufferedImage[] images;
        volatile boolean failed;
    }
    private Album album;

    private Future<?> task;
    private int selected;
    private boolean preview;

    void close() {
        if (task != null) task.cancel(true);
        task = null;
        album = null;
    }

    void open(Path dir) {
        close();
        selected = 0;
        preview = false;
        Album target = album = new Album();
        task = IO.submit(() -> {
            List<Photo> found;
            try (var paths = Files.list(dir)) {
                found = paths.filter(p -> p.toString().toLowerCase(Locale.ROOT).endsWith(".png"))
                    .filter(p -> Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))
                    .map(p -> new Photo(p,p.toFile().lastModified()))
                    .sorted(Comparator.comparingLong(Photo::modified).reversed()).toList();
            } catch (NoSuchFileException e) {
                found = List.of();
            } catch (Exception e) {
                if (!Thread.currentThread().isInterrupted()) target.failed = true;
                return;
            }
            if (Thread.currentThread().isInterrupted()) return;
            target.files = found;
            load(target,0);
        });
    }

    private static void load(Album target, int first) {
        var photos=target.files;
        BufferedImage[] page = new BufferedImage[6];
        for (int i=0;i<6 && first+i<photos.size();i++) {
            if (Thread.currentThread().isInterrupted()) return;
            page[i] = read(photos.get(first+i).file());
        }
        if (!Thread.currentThread().isInterrupted()) target.images = page;
    }

    private static BufferedImage read(Path file) {
        try (var input = ImageIO.createImageInputStream(file.toFile())) {
            var reader = ImageIO.getImageReadersByFormatName("png").next();
            try {
                reader.setInput(input,true,true);
                int w=reader.getWidth(0), h=reader.getHeight(0);
                if (w>32768 || h>32768 || (long)w*h>100_000_000) return null;
                var params=reader.getDefaultReadParam();
                int step=Math.max(1,Math.max(w,h)/320);
                params.setSourceSubsampling(step,step,0,0);
                return reader.read(0,params);
            } finally { reader.dispose(); }
        } catch (Exception e) { return null; }
    }

    boolean press(int key) {
        if (key==3 && !preview) return true;
        var list=album.files;
        if (list==null || list.isEmpty()) return false;
        if (key==5) preview=!preview;
        else {
            int old=selected/6;
            selected=Math.floorMod(selected+(key==1 || key==3 ? -1 : 1),list.size());
            if (old!=selected/6) {
                task.cancel(true);
                Album target=album=new Album();
                target.files=list;
                int first=selected/6*6;
                task=IO.submit(() -> load(target,first));
            }
        }
        return false;
    }

    private static void paint(Handset h, BufferedImage img, int x,int y,int w,int height,boolean crop) {
        if (img==null) { h.small("Error",x+w/2,y+height/2-3,ORANGE); return; }
        double sx=(double)img.getWidth()/w, sy=(double)img.getHeight()/height;
        double scale=crop ? Math.min(sx,sy) : Math.max(sx,sy);
        for (int j=0;j<height;j++) for (int i=0;i<w;i++) {
            int u=(int)Math.floor((i+.5-w/2.0)*scale+img.getWidth()/2.0);
            int v=(int)Math.floor((j+.5-height/2.0)*scale+img.getHeight()/2.0);
            if (u>=0 && v>=0 && u<img.getWidth() && v<img.getHeight())
                h.pixels[(y+j)*122+x+i]=img.getRGB(u,v)|0xff000000;
        }
    }

    void draw(Handset h,Link link,String confirm) {
        h.frame("Gallery",link);
        var list=album.files;
        var page=album.images;
        if (list==null || list.isEmpty()) {
            h.label(album.failed ? "Folder error" : list==null ? "Loading..." : "No photos yet",61,118,WHITE);
        } else {
            if (page==null) h.label("Loading...",61,118,WHITE);
            else if (preview) {
                h.box(7,48,108,140,6,INK);
                paint(h,page[selected%6],8,49,106,138,false);
                h.small(list.get(selected).file().getFileName().toString(),61,192,WHITE);
            } else {
                for (int i=0;i<6 && selected/6*6+i<list.size();i++) {
                    int x=11+i%2*52,y=50+i/2*47;
                    h.box(x-2,y-2,51,45,3,i==selected%6 ? ORANGE : INK);
                    paint(h,page[i],x,y,47,41,true);
                }
                h.label((selected+1)+" / "+list.size(),61,193,WHITE);
            }
        }
        h.finish(preview ? confirm+"  Grid" : "< Home  "+confirm+" View");
    }
}
