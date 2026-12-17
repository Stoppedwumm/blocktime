package net.stoppedwumm.blocktime;

import java.nio.file.*;
import java.util.*;

public final class InboxTest {
    private static final Handset panel=new Handset();
    private static final Link link=new Link();

    static boolean has(String text) {
        return panel.labels.stream().anyMatch(l->l.text().equals(text));
    }
    static void waitForInbox(Messages m) throws Exception {
        m.open(List.of(),"Me");
        for (int i=0;i<200;i++) {
            m.draw(panel,link,"Alt");
            if (!has("Loading...")) return;
            Thread.sleep(10);
        }
        throw new AssertionError("Inbox didn't load");
    }
    static void openFirst(Messages m) {
        m.press(2,cmd->{throw new AssertionError(cmd);});
        m.press(5,cmd->{throw new AssertionError(cmd);});
        m.draw(panel,link,"Alt");
    }
    public static void main(String[] args) throws Exception {
        var root=Files.createTempDirectory("blocktime-inbox");
        var user=UUID.randomUUID();
        try {
            assert Messages.whisperCommand("@a","secret")==null;
            assert Messages.whisperCommand("Bob","one\ntwo")==null;
            assert Messages.whisperCommand("Bob"," ")==null;
            assert Messages.whisperCommand("Bob","hello").equals("msg Bob hello");
            var first=new Messages();
            first.connect(root,user,"server:a");
            first.receive("Bob",false,"Grüße");
            first.receive("Bob",true,"Hi there");
            assert first.unread()==1;
            waitForInbox(first);
            openFirst(first);
            assert first.unread()==0 && has("Grüße") && has("Hi there");
            var second=new Messages();
            second.connect(root,user,"server:a");
            waitForInbox(second);
            openFirst(second);
            assert has("Grüße") && has("Hi there");
            assert panel.labels.stream().filter(l->l.text().equals("Hi there")).count()==1;
            second.connect(root,user,"server:b");
            waitForInbox(second);
            assert !has("Bob");
            second.connect(root,UUID.randomUUID(),"server:a");
            waitForInbox(second);
            assert !has("Bob");
            panel.editor("Search","A".repeat(220)+"ß",221,230,link);
            assert has("221 / 230");
            assert panel.labels.stream().anyMatch(l->l.text().endsWith("ß|"));
            System.out.println("Whisper validation, unread, persistence, isolation and cursor passed");
        } finally {
            try (var files=Files.walk(root)) {
                for (var f:files.sorted(Comparator.reverseOrder()).toList()) Files.delete(f);
            }
        }
    }
}
