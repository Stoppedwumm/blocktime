package net.stoppedwumm.blocktime;

import java.util.*;
import java.util.function.Supplier;

/** Client-side menu shared by both loaders. Only the selected player's name leaves the client. */
final class Contacts {
    record Entry(String code, String name, String status) {}
    record Book(String code, List<Entry> friends, List<Entry> inbox, List<Entry> sent) {
        static Book parse(String[] parts) {
            return new Book(parts[1], entries(parts[2]), entries(parts[3]), entries(parts[4]));
        }
        private static List<Entry> entries(String data) {
            if (data.isEmpty()) return List.of();
            return Arrays.stream(data.split(",")).map(row -> {
                String[] fields = row.split(":");
                return new Entry(fields[0], fields[1], fields[2]);
            }).toList();
        }
    }

    private Entry selected;
    private String screen;
    private int index;
    private char[] digits;
    private final Supplier<List<String>> roster;
    private List<Entry> entries = List.of();
    private List<String> nearby = List.of();

    Contacts(Supplier<List<String>> roster) { this.roster = roster; }
    void open(String screen) {
        this.screen = screen;
        index = 0;
        if (screen.equals("Enter code")) digits = "00000000".toCharArray();
    }

    void draw(Handset display, Link link, String confirm) {
        var book = link.book;
        String[] rows;
        String footer = "< Back";
        if (book == null) {
            rows = new String[]{link.state[0].equals("offline") ? "Offline" : "Update relay"};
        } else {
            footer = "ID " + book.code();
            rows = switch (screen) {
                case "Friends" -> new String[]{"My friends ("+book.friends().size()+")", "This server",
                    "Add by code", "Requests ("+book.inbox().size()+")", "Sent ("+book.sent().size()+")"};
                case "Enter code" -> {
                    footer = "Up / down: digit";
                    confirm += "  Send";
                    yield new String[]{new String(digits)};
                }
                case "This server" -> {
                    var available = Arrays.asList(link.state[2].split(","));
                    nearby = roster.get().stream().filter(available::contains).sorted().toList();
                    yield nearby.isEmpty() ? new String[]{"No players"} : nearby.toArray(String[]::new);
                }
                case "Friend", "Request", "Pending", "Invite", "Remove?" -> {
                    footer = selected.code().isEmpty() ? "This server" : "ID " + selected.code();
                    yield switch (screen) {
                        case "Request" -> new String[]{"Accept", "Decline"};
                        case "Pending" -> new String[]{"Cancel request"};
                        case "Invite" -> new String[]{"Send request"};
                        case "Remove?" -> new String[]{"Keep", "Remove"};
                        default -> new String[]{switch (selected.status()) {
                            case "idle" -> "Call";
                            case "offline" -> "Offline";
                            default -> "Busy";
                        }, "Remove friend"};
                    };
                }
                default -> {
                    entries = switch (screen) {
                        case "Requests" -> book.inbox();
                        case "Sent" -> book.sent();
                        default -> book.friends();
                    };
                    yield entries.isEmpty() ? new String[]{"Empty"} : entries.stream()
                        .map(e -> screen.equals("My friends") ? switch (e.status()) {
                            case "offline" -> "- " + e.name();
                            case "idle" -> "+ " + e.name();
                            default -> "* " + e.name();
                        } : e.name()).toArray(String[]::new);
                }
            };
        }
        String title = switch (screen) {
            case "Request", "Friend", "Pending", "Invite" -> selected.name();
            default -> screen;
        };
        display.contacts(title, rows, index, link, confirm, footer, screen.equals("Enter code") && book != null);
    }

    // Return true when backing out to the launcher.
    boolean press(int key, Link link) {
        link.notice = "";
        if (link.book == null) return key == 3;
        if (screen.equals("Enter code")) {
            if (key == 3 && index == 0) open("Friends");
            else if (key == 3 || key == 4) index = Math.floorMod(index + (key == 3 ? -1 : 1), 8);
            else if (key == 5) { link.command("request " + new String(digits)); open("Friends"); }
            else digits[index] = (char)('0' + Math.floorMod(digits[index] - '0' + (key == 1 ? 1 : -1), 10));
            return false;
        }
        if (key == 3) {
            if (screen.equals("Friends")) return true;
            open(switch (screen) {
                case "Request" -> "Requests";
                case "Friend" -> "My friends";
                case "Pending" -> "Sent";
                case "Invite" -> "This server";
                case "Remove?" -> "Friend";
                default -> "Friends";
            });
            return false;
        }
        int count = switch (screen) {
            case "Friends" -> 5;
            case "Friend", "Request", "Remove?" -> 2;
            case "Invite", "Pending" -> 1;
            case "This server" -> nearby.size();
            default -> entries.size();
        };
        if (count == 0) return false;
        index = Math.min(index, count-1);
        if (key != 5) { index = Math.floorMod(index + (key == 1 ? -1 : 1), count); return false; }
        switch (screen) {
            case "Friends" -> open(List.of("My friends","This server","Enter code","Requests","Sent").get(index));
            case "This server" -> { selected = new Entry("",nearby.get(index),""); open("Invite"); }
            case "Invite" -> { link.command("nearby " + selected.name()); open("Friends"); }
            case "My friends", "Requests", "Sent" -> {
                selected = entries.get(index);
                open(screen.equals("My friends") ? "Friend" : screen.equals("Requests") ? "Request" : "Pending");
            }
            case "Friend" -> {
                if (index == 1) open("Remove?");
                else if (selected.status().equals("idle"))
                    link.command("dial " + selected.code() + " " + selected.name());
            }
            case "Remove?", "Request", "Pending" -> {
                if (!screen.equals("Remove?") || index == 1)
                    link.command((screen.equals("Request") && index == 0 ? "approve " : "remove ") + selected.code());
                open("Friends");
            }
        }
        return false;
    }
}
