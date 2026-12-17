package net.stoppedwumm.blocktime;

import java.nio.file.*;
import java.util.Scanner;

/** Test-only driver for the real local bridge. Uses no Minecraft profile. */
public class PairFixture {
    public static void main(String[] args) throws Exception {
        Path config=Files.createTempDirectory("blocktime-pair");
        MediaBridge bridge=new MediaBridge();
        try (Scanner lines=new Scanner(System.in)) {
            while (lines.hasNextLine()) {
                switch (lines.nextLine()) {
                    case "video" -> bridge.show(bridge.video,config);
                    case "music" -> bridge.show(bridge.music,config);
                    case "hide" -> bridge.hide();
                    case "restart" -> { bridge.close(); bridge=new MediaBridge(); }
                    case "fallback" -> { System.out.println(bridge.shouldLaunch()); continue; }
                    case "quit" -> { return; }
                    default -> throw new AssertionError();
                }
                System.out.println(bridge.code()+" "+bridge.paired());
            }
        } finally {
            bridge.close();
            Files.deleteIfExists(config.resolve("blocktime-media.key"));
            Files.deleteIfExists(config);
        }
    }
}
