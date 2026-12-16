import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Vector;

import javax.microedition.io.Connector;
import javax.microedition.io.HttpConnection;
import javax.microedition.lcdui.Alert;
import javax.microedition.lcdui.AlertType;
import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.ChoiceGroup;
import javax.microedition.lcdui.Command;
import javax.microedition.lcdui.CommandListener;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Form;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import javax.microedition.lcdui.Item;
import javax.microedition.lcdui.ItemCommandListener;
import javax.microedition.lcdui.List;
import javax.microedition.lcdui.StringItem;
import javax.microedition.lcdui.TextBox;
import javax.microedition.lcdui.TextField;
import javax.microedition.midlet.MIDlet;
import javax.microedition.rms.RecordStore;

/**
 * SchnellWeg for the Nokia 6303i: connections (public transport and walking,
 * with real time), departures at a stop and a map picture rendered by the
 * server. Talks only to the nokia-schnellweg bridge, encrypted like 1 Signal.
 */
public class SchnellWeg extends MIDlet implements CommandListener, ItemCommandListener {
    private static final String STORE = "schnellweg";

    private final Command cBack = new Command("Zurück", Command.BACK, 1);
    private final Command cOk = new Command("OK", Command.OK, 1);
    private final Command cSearch = new Command("Suchen", Command.OK, 1);
    private final Command cSelect = new Command("Wählen", Command.ITEM, 1);
    private final Command cSwap = new Command("Tauschen", Command.SCREEN, 3);
    private final Command cLater = new Command("Später", Command.SCREEN, 2);
    private final Command cRefresh = new Command("Aktualisieren", Command.SCREEN, 3);
    private final Command cMap = new Command("Karte", Command.SCREEN, 2);
    private final Command cDetails = new Command("Details", Command.ITEM, 1);
    private final Command cExit = new Command("Beenden", Command.EXIT, 9);
    private final Command cSave = new Command("Speichern", Command.OK, 1);

    private Display display;
    private Crypto crypto;
    private String baseUrl = "";
    private String key = "";
    private long offset;

    private List menu;
    private Form trip;
    private StringItem fromItem;
    private StringItem toItem;
    private ChoiceGroup whenChoice;
    private TextField timeField;
    private Form settings;
    private TextField urlField;
    private TextField keyField;

    // Places: {name, lat, lon}
    private String[] from;
    private String[] to;
    private String[][] favs;

    // Picker: what a chosen place is for (0 from, 1 to, 2 map, 3 stops near it)
    private int pickFor;
    private List pickList;
    private String[][] pickPlaces;
    private Displayable pickBack;

    // Connections
    private String rid;
    private Vector journeys; // String[] per journey
    private Vector steps;    // Vector of String[] per journey
    private List results;
    private int chosen;
    private Form details;

    // Departures
    private List stopList;
    private String[] stopNames;
    private List depList;
    private String depStop;

    private MapView map;

    protected void startApp() {
        if (display != null) {
            return;
        }
        display = Display.getDisplay(this);
        loadSettings();
        menu = new List("SchnellWeg", List.IMPLICIT);
        menu.append("Verbindung", null);
        menu.append("Abfahrten", null);
        menu.append("Karte", null);
        menu.append("Einstellungen", null);
        menu.addCommand(cExit);
        menu.setCommandListener(this);
        buildTrip();
        display.setCurrent(menu);
        if (baseUrl.length() == 0 || key.length() == 0) {
            showSettings();
        } else {
            loadFavs(false);
        }
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean unconditional) {
        saveSettings();
    }

    // --- screens -------------------------------------------------------------

    private void buildTrip() {
        trip = new Form("Verbindung");
        fromItem = new StringItem("Von", "", Item.BUTTON);
        toItem = new StringItem("Nach", "", Item.BUTTON);
        fromItem.setDefaultCommand(cSelect);
        toItem.setDefaultCommand(cSelect);
        fromItem.setItemCommandListener(this);
        toItem.setItemCommandListener(this);
        whenChoice = new ChoiceGroup("Zeit", ChoiceGroup.POPUP, new String[] {"jetzt", "ab", "an"}, null);
        timeField = new TextField("Uhrzeit (hh:mm)", "", 5, TextField.ANY);
        trip.append(fromItem);
        trip.append(toItem);
        trip.append(whenChoice);
        trip.append(timeField);
        trip.addCommand(cSearch);
        trip.addCommand(cSwap);
        trip.addCommand(cBack);
        trip.setCommandListener(this);
        showPlaces();
    }

    private void showPlaces() {
        fromItem.setText(from == null ? "(wählen)" : from[0]);
        toItem.setText(to == null ? "(wählen)" : to[0]);
    }

    private void showSettings() {
        settings = new Form("Einstellungen");
        urlField = new TextField("Adresse", baseUrl, 200, TextField.URL);
        keyField = new TextField("Schlüssel", key, 64, TextField.ANY);
        settings.append(urlField);
        settings.append(keyField);
        settings.addCommand(cSave);
        settings.addCommand(cBack);
        settings.setCommandListener(this);
        display.setCurrent(settings);
    }

    /** Place picker: search plus the favourites (the same as in the SchnellWeg app). */
    private void pick(int purpose, Displayable back) {
        pickFor = purpose;
        pickBack = back;
        pickList = new List(purpose == 0 ? "Von" : purpose == 1 ? "Nach" : "Ort", List.IMPLICIT);
        pickList.append("Suchen …", null);
        int n = favs == null ? 0 : favs.length;
        pickPlaces = new String[n][];
        for (int i = 0; i < n; i++) {
            pickPlaces[i] = favs[i];
            pickList.append("* " + favs[i][0], null);
        }
        pickList.append("Favoriten neu laden", null);
        pickList.addCommand(cBack);
        pickList.setCommandListener(this);
        display.setCurrent(pickList);
    }

    private void placeChosen(String[] p) {
        if (pickFor == 0) {
            from = p;
        } else if (pickFor == 1) {
            to = p;
        }
        if (pickFor <= 1) {
            saveSettings();
            showPlaces();
            display.setCurrent(trip);
            if (from != null && to != null && pickFor == 1) {
                searchRoute(null);
            }
        } else if (pickFor == 2) {
            openMap(p[1], p[2], null, 0, p[1], p[2], menu);
        } else {
            searchStops("nah\t" + p[1] + "\t" + p[2]);
        }
    }

    private void askText(String title, final int what) {
        TextBox tb = new TextBox(title, "", 60, TextField.ANY);
        tb.addCommand(cOk);
        tb.addCommand(cBack);
        tb.setCommandListener(new CommandListener() {
            public void commandAction(Command c, Displayable d) {
                String q = ((TextBox) d).getString().trim();
                if (c == cBack || q.length() == 0) {
                    display.setCurrent(what == 0 ? (Displayable) pickList : menu);
                } else if (what == 0) {
                    searchPlace(q);
                } else {
                    searchStops("halte\t" + q);
                }
            }
        });
        display.setCurrent(tb);
    }

    private void waiting(String what) {
        Form f = new Form("SchnellWeg");
        f.append(what + " …");
        display.setCurrent(f);
    }

    // --- actions (network in a thread) ---------------------------------------------

    private abstract class Job implements Runnable {
        private final Displayable back;

        Job(String what, Displayable back) {
            this.back = back;
            waiting(what);
            new Thread(this).start();
        }

        public void run() {
            try {
                work();
            } catch (RuntimeException e) {
                error(e.getMessage() == null ? e.toString() : e.getMessage(), back);
            }
        }

        abstract void work();
    }

    private void loadFavs(final boolean show) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String[] lines = split(text(call("fav")), '\n');
                    String[][] f = new String[lines.length][];
                    for (int i = 0; i < lines.length; i++) {
                        String[] x = split(lines[i], '\t');
                        f[i] = new String[] {x[0], x[2], x[3]};
                    }
                    favs = f;
                    if (show) {
                        pick(pickFor, pickBack);
                    }
                } catch (RuntimeException e) {
                    if (show) {
                        error(e.getMessage(), pickList);
                    }
                }
            }
        }).start();
    }

    private void searchPlace(final String q) {
        new Job("Suche", pickList) {
            void work() {
                String[] lines = split(text(call("suche\t" + q)), '\n');
                if (lines.length == 0) {
                    throw new RuntimeException("Nichts gefunden");
                }
                final String[][] p = new String[lines.length][];
                List l = new List("Treffer", List.IMPLICIT);
                for (int i = 0; i < lines.length; i++) {
                    String[] x = split(lines[i], '\t');
                    p[i] = new String[] {x[0], x[2], x[3]};
                    l.append(x[0] + (x[1].length() > 0 ? " (" + x[1] + ")" : ""), null);
                }
                l.addCommand(cBack);
                l.setCommandListener(new CommandListener() {
                    public void commandAction(Command c, Displayable d) {
                        if (c == List.SELECT_COMMAND) {
                            placeChosen(p[((List) d).getSelectedIndex()]);
                        } else {
                            display.setCurrent(pickList);
                        }
                    }
                });
                display.setCurrent(l);
            }
        };
    }

    private void searchRoute(final String cmd) {
        if (cmd == null && (from == null || to == null)) {
            error("Start und Ziel wählen", trip);
            return;
        }
        String req = cmd;
        if (req == null) {
            String t = timeField.getString().trim();
            int w = whenChoice.getSelectedIndex();
            if (w == 0) {
                t = "";
            } else if (t.length() == 4 && t.indexOf(':') < 0) {
                t = t.substring(0, 2) + ":" + t.substring(2);
            } else if (t.length() < 4 || t.indexOf(':') < 1) {
                error("Uhrzeit als hh:mm", trip);
                return;
            }
            req = "route\t" + from[1] + "\t" + from[2] + "\t" + to[1] + "\t" + to[2] + "\t" + t
                    + "\t" + (w == 2 ? "1" : "0");
        }
        final String r = req;
        new Job("Suche Verbindungen", cmd == null ? (Displayable) trip : results) {
            void work() {
                showResults(split(text(call(r)), '\n'));
            }
        };
    }

    /** R rid rt / J dep arr minutes lines changes late first warn / S time F|W text */
    private void showResults(String[] lines) {
        journeys = new Vector();
        steps = new Vector();
        Vector cur = null;
        boolean rt = false;
        for (int i = 0; i < lines.length; i++) {
            String[] f = split(lines[i], '\t');
            if ("R".equals(f[0])) {
                rid = f[1];
                rt = "1".equals(f[2]);
            } else if ("J".equals(f[0])) {
                journeys.addElement(f);
                cur = new Vector();
                steps.addElement(cur);
            } else if ("S".equals(f[0]) && cur != null) {
                cur.addElement(f);
            }
        }
        results = new List(rt ? (to != null ? "> " + to[0] : "Verbindungen") : "ohne Echtzeit", List.IMPLICIT);
        for (int i = 0; i < journeys.size(); i++) {
            String[] j = (String[]) journeys.elementAt(i);
            String late = j[6].length() == 0 ? "" : "0".equals(j[6]) ? " ok" : " (" + plus(j[6]) + ")";
            String s = j[1] + "-" + j[2] + late + "  " + j[3] + " min\n" + j[4]
                    + ("0".equals(j[5]) ? "" : ", " + j[5] + "x um") + (j[7].length() > 0 ? "\n" + j[7] : "")
                    + (j.length > 8 && j[8].length() > 0 ? "\n! " + j[8] : "");
            results.append(s, null);
        }
        results.addCommand(cDetails);
        results.addCommand(cLater);
        results.addCommand(cRefresh);
        results.addCommand(cMap);
        results.addCommand(cBack);
        results.setCommandListener(this);
        if (chosen >= journeys.size()) {
            chosen = 0;
        }
        if (journeys.size() > 0) {
            results.setSelectedIndex(chosen, true);
        }
        display.setCurrent(results);
    }

    private static String plus(String n) {
        return n.startsWith("-") ? n : "+" + n;
    }

    private void showDetails(int i) {
        chosen = i;
        String[] j = (String[]) journeys.elementAt(i);
        details = new Form(j[1] + "-" + j[2] + " (" + j[3] + " min)");
        if (j.length > 8 && j[8].length() > 0) {
            details.append(new StringItem(null, "! " + j[8] + "\n"));
        }
        Font bold = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_BOLD, Font.SIZE_SMALL);
        Vector s = (Vector) steps.elementAt(i);
        for (int k = 0; k < s.size(); k++) {
            String[] f = (String[]) s.elementAt(k);
            StringItem it = new StringItem(f[1], f[3] + "\n");
            if ("F".equals(f[2])) {
                it.setFont(bold);
            }
            details.append(it);
        }
        details.addCommand(cMap);
        details.addCommand(cBack);
        details.setCommandListener(this);
        display.setCurrent(details);
    }

    private void searchStops(final String req) {
        new Job("Suche Haltestellen", menu) {
            void work() {
                String[] lines = split(text(call(req)), '\n');
                stopNames = new String[lines.length];
                stopList = new List("Haltestellen", List.IMPLICIT);
                for (int i = 0; i < lines.length; i++) {
                    String[] f = split(lines[i], '\t');
                    stopNames[i] = f[0];
                    stopList.append(f[0] + (f.length > 1 && f[1].length() > 0 ? " (" + f[1] + ")" : ""), null);
                }
                stopList.addCommand(cBack);
                stopList.setCommandListener(SchnellWeg.this);
                display.setCurrent(stopList);
            }
        };
    }

    /** First line: name, real time 1|0; then: plan line headsign late state */
    private void departures(final String stop) {
        depStop = stop;
        new Job("Lade Abfahrten", stopList != null ? (Displayable) stopList : menu) {
            void work() {
                String[] lines = split(text(call("abf\t" + stop)), '\n');
                String[] head = split(lines[0], '\t');
                List l = new List(head[0] + ("1".equals(head[1]) ? "" : " (Plan)"), List.IMPLICIT);
                for (int i = 1; i < lines.length; i++) {
                    String[] f = split(lines[i], '\t');
                    String late = f[3].length() == 0 || "0".equals(f[3]) ? "" : " " + plus(f[3]);
                    l.append(f[4] + "  " + f[1] + " " + f[2] + "\n" + f[0] + late, null);
                }
                if (lines.length == 1) {
                    l.append("Keine Abfahrten in den nächsten 2 h", null);
                }
                l.addCommand(cRefresh);
                l.addCommand(cBack);
                l.setCommandListener(SchnellWeg.this);
                depList = l;
                display.setCurrent(l);
            }
        };
    }

    private void openMap(String lat, String lon, String route, int j, String mlat, String mlon, Displayable back) {
        map = new MapView(back);
        map.route = route;
        map.journey = j;
        map.lat = lat;
        map.lon = lon;
        map.mlat = mlat;
        map.mlon = mlon;
        display.setCurrent(map);
        map.load(0, 0, 0);
    }

    // --- commands --------------------------------------------------------------------

    public void commandAction(Command c, Item item) {
        pick(item == fromItem ? 0 : 1, trip);
    }

    public void commandAction(Command c, Displayable d) {
        if (c == cExit) {
            destroyApp(true);
            notifyDestroyed();
        } else if (d == menu) {
            int i = menu.getSelectedIndex();
            if (i == 0) {
                display.setCurrent(trip);
            } else if (i == 1) {
                showDepartureMenu();
            } else if (i == 2) {
                pick(2, menu);
            } else {
                showSettings();
            }
        } else if (d == settings) {
            if (c == cSave) {
                baseUrl = trimSlash(urlField.getString().trim());
                key = keyField.getString().trim();
                crypto = null;
                saveSettings();
                loadFavs(false);
            }
            display.setCurrent(menu);
        } else if (d == trip) {
            if (c == cSearch) {
                searchRoute(null);
            } else if (c == cSwap) {
                String[] t = from;
                from = to;
                to = t;
                showPlaces();
            } else {
                display.setCurrent(menu);
            }
        } else if (d == pickList) {
            int i = pickList.getSelectedIndex();
            if (c != List.SELECT_COMMAND) {
                display.setCurrent(pickBack);
            } else if (i == 0) {
                askText("Ort suchen", 0);
            } else if (i == pickList.size() - 1) {
                waiting("Lade Favoriten");
                loadFavs(true);
            } else {
                placeChosen(pickPlaces[i - 1]);
            }
        } else if (d == results) {
            if (c == List.SELECT_COMMAND || c == cDetails) {
                if (journeys.size() > 0) {
                    showDetails(results.getSelectedIndex());
                }
            } else if (c == cLater) {
                chosen = 0;
                searchRoute("spaeter\t" + rid);
            } else if (c == cRefresh) {
                chosen = Math.max(0, results.getSelectedIndex());
                searchRoute("neu\t" + rid);
            } else if (c == cMap) {
                chosen = Math.max(0, results.getSelectedIndex());
                openMap(null, null, rid, chosen, null, null, results);
            } else {
                display.setCurrent(trip);
            }
        } else if (d == details) {
            if (c == cMap) {
                openMap(null, null, rid, chosen, null, null, details);
            } else {
                display.setCurrent(results);
            }
        } else if (d == stopList) {
            if (c == List.SELECT_COMMAND) {
                departures(stopNames[stopList.getSelectedIndex()]);
            } else {
                display.setCurrent(menu);
            }
        } else if (d == depList) {
            if (c == cRefresh || c == List.SELECT_COMMAND) {
                departures(depStop);
            } else {
                display.setCurrent(stopList != null ? (Displayable) stopList : menu);
            }
        }
    }

    private void showDepartureMenu() {
        List l = new List("Abfahrten", List.IMPLICIT);
        l.append("Haltestelle suchen …", null);
        l.append("In der Nähe von …", null);
        if (depStop != null) {
            l.append(depStop, null);
        }
        l.addCommand(cBack);
        l.setCommandListener(new CommandListener() {
            public void commandAction(Command c, Displayable d) {
                int k = ((List) d).getSelectedIndex();
                if (c != List.SELECT_COMMAND) {
                    display.setCurrent(menu);
                } else if (k == 0) {
                    askText("Haltestelle", 1);
                } else if (k == 1) {
                    pick(3, d);
                } else {
                    stopList = null;
                    departures(depStop);
                }
            }
        });
        display.setCurrent(l);
    }

    // --- map --------------------------------------------------------------------------

    /** Full-screen map picture: 2/4/6/8 or the joystick move, # 3 or centre zoom in, * 1 zoom out, 0 back. */
    private class MapView extends Canvas implements CommandListener {
        private final Displayable back;
        String route;
        int journey;
        String lat;
        String lon;
        String mlat;
        String mlon;
        int zoom;
        private Image image;
        private String status = "Lade Karte …";
        private boolean busy;
        private int pendX;
        private int pendY;
        private int pendZ;
        private boolean first = true;

        MapView(Displayable back) {
            this.back = back;
            setFullScreenMode(true);
            addCommand(cBack);
            setCommandListener(this);
        }

        public void commandAction(Command c, Displayable d) {
            map = null;
            image = null;
            display.setCurrent(back);
        }

        void load(int dx, int dy, int dz) {
            synchronized (this) {
                pendX += dx;
                pendY += dy;
                pendZ += dz;
                if (busy) {
                    return;
                }
                busy = true;
            }
            status = "Lade …";
            repaint();
            new Thread(new Runnable() {
                public void run() {
                    while (true) {
                        int x;
                        int y;
                        int z;
                        boolean again;
                        synchronized (MapView.this) {
                            x = pendX;
                            y = pendY;
                            z = pendZ;
                            pendX = 0;
                            pendY = 0;
                            pendZ = 0;
                            again = first || x != 0 || y != 0 || z != 0;
                            first = false;
                            if (!again) {
                                busy = false;
                            }
                        }
                        if (!again) {
                            status = null;
                            repaint();
                            return;
                        }
                        try {
                            fetch(x, y, z);
                        } catch (RuntimeException e) {
                            synchronized (MapView.this) {
                                busy = false;
                                pendX = 0;
                                pendY = 0;
                                pendZ = 0;
                            }
                            status = e.getMessage();
                            repaint();
                            return;
                        } catch (OutOfMemoryError e) {
                            synchronized (MapView.this) {
                                busy = false;
                            }
                            status = "Zu wenig Speicher";
                            repaint();
                            return;
                        }
                    }
                }
            }).start();
        }

        private void fetch(int dx, int dy, int dz) {
            int z = zoom;
            if (lat != null && dz != 0) {
                z = Math.max(3, Math.min(18, z + dz));
            }
            String req = "karte\t" + getWidth() + "\t" + getHeight() + "\t" + (lat == null ? "" : lat) + "\t"
                    + (lon == null ? "" : lon) + "\t" + z + "\t" + dx + "\t" + dy + "\t"
                    + (route == null ? "" : route) + "\t" + journey + "\t" + (mlat == null ? "" : mlat)
                    + "\t" + (mlon == null ? "" : mlon);
            image = null; // room for the next picture
            byte[] b = call(req);
            int nl = 0;
            while (nl < b.length && b[nl] != '\n') {
                nl++;
            }
            String[] f = split(text(b, 0, nl), '\t');
            Image img = Image.createImage(b, nl + 1, b.length - nl - 1);
            b = null;
            lat = f[0];
            lon = f[1];
            zoom = Integer.parseInt(f[2]);
            image = img;
            status = "Lade …";
            repaint();
        }

        protected void paint(Graphics g) {
            int w = getWidth();
            int h = getHeight();
            g.setColor(0xEEEEEE);
            g.fillRect(0, 0, w, h);
            Image img = image;
            if (img != null) {
                g.drawImage(img, w / 2, h / 2, Graphics.HCENTER | Graphics.VCENTER);
            }
            Font f = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
            g.setFont(f);
            String s = status != null ? status : "Z" + zoom + "  #+ *-  0 zurück";
            g.setColor(0xFFFFFF);
            g.fillRect(0, h - f.getHeight() - 2, Math.min(w, f.stringWidth(s) + 6), f.getHeight() + 2);
            g.setColor(0x000000);
            g.drawString(s, 3, h - 1, Graphics.LEFT | Graphics.BOTTOM);
        }

        protected void keyPressed(int k) {
            int sx = getWidth() / 2;
            int sy = getHeight() / 2;
            int a = 0;
            if (k < KEY_NUM0 || k > KEY_NUM9) {
                try {
                    a = getGameAction(k);
                } catch (IllegalArgumentException e) {
                }
            }
            if (k == KEY_NUM2 || a == UP) {
                load(0, -sy, 0);
            } else if (k == KEY_NUM8 || a == DOWN) {
                load(0, sy, 0);
            } else if (k == KEY_NUM4 || a == LEFT) {
                load(-sx, 0, 0);
            } else if (k == KEY_NUM6 || a == RIGHT) {
                load(sx, 0, 0);
            } else if (k == KEY_POUND || k == KEY_NUM3 || a == FIRE) {
                load(0, 0, 1);
            } else if (k == KEY_STAR || k == KEY_NUM1) {
                load(0, 0, -1);
            } else if (k == KEY_NUM0 || k == -7 || k == -6) {
                commandAction(cBack, this);
            }
        }

        protected void keyRepeated(int k) {
            keyPressed(k);
        }
    }

    // --- protocol (as in 1 Signal) ------------------------------------------------------

    /** Sends one encrypted request and returns the answer after "OK\n". */
    private byte[] call(String header) {
        if (baseUrl.length() == 0 || key.length() == 0) {
            throw new RuntimeException("Adresse und Schlüssel fehlen (Einstellungen)");
        }
        if (crypto == null) {
            crypto = new Crypto(key);
        }
        for (int attempt = 0;; attempt++) {
            byte[] plain;
            try {
                plain = exchange(header);
            } catch (SecurityException e) {
                throw new RuntimeException("Zugriff nicht erlaubt");
            } catch (IOException e) {
                if (attempt == 0) {
                    continue;
                }
                throw new RuntimeException("Keine Verbindung: " + e.getMessage());
            }
            int nl = 0;
            while (nl < plain.length && plain[nl] != '\n') {
                nl++;
            }
            String status = text(plain, 0, nl);
            if ("OK".equals(status)) {
                int start = Math.min(nl + 1, plain.length);
                byte[] body = new byte[plain.length - start];
                System.arraycopy(plain, start, body, 0, body.length);
                return body;
            }
            String[] f = split(status, '\t');
            if (f.length >= 3 && "ZEIT".equals(f[1]) && attempt == 0) {
                offset = Long.parseLong(f[2]) - System.currentTimeMillis();
                continue;
            }
            throw new RuntimeException(f.length >= 2 ? f[1] : status);
        }
    }

    private byte[] exchange(String header) throws IOException {
        HttpConnection hc = null;
        OutputStream out = null;
        InputStream in = null;
        try {
            byte[] h = Crypto.utf8((System.currentTimeMillis() + offset) + "\t" + header);
            int len = 4 + h.length;
            byte[] frame = new byte[12 + len + 16];
            byte[] nonce = crypto.nonce();
            System.arraycopy(nonce, 0, frame, 0, 12);
            frame[12] = (byte) (h.length >>> 24);
            frame[13] = (byte) (h.length >>> 16);
            frame[14] = (byte) (h.length >>> 8);
            frame[15] = (byte) h.length;
            System.arraycopy(h, 0, frame, 16, h.length);
            new Crypto.ChaCha(crypto.upEnc, nonce).crypt(frame, 12, len);
            Crypto.Hmac mac = new Crypto.Hmac(crypto.upMac);
            mac.update(frame, 0, 12 + len);
            System.arraycopy(mac.finish(), 0, frame, 12 + len, 16);

            hc = (HttpConnection) Connector.open(baseUrl + "/x");
            hc.setRequestMethod(HttpConnection.POST);
            hc.setRequestProperty("Content-Type", "application/octet-stream");
            hc.setRequestProperty("Connection", "close");
            hc.setRequestProperty("Content-Length", String.valueOf(frame.length));
            out = hc.openOutputStream();
            out.write(frame);

            int code = hc.getResponseCode();
            long expected = hc.getLength();
            in = hc.openInputStream();
            ByteArrayOutputStream body = new ByteArrayOutputStream(expected > 0 ? (int) expected : 1024);
            byte[] buf = new byte[1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                body.write(buf, 0, n);
                if (expected > 0 && body.size() >= expected) {
                    break;
                }
            }
            if (code == 403) {
                throw new RuntimeException("Schlüssel falsch");
            }
            if (code != 200) {
                throw new RuntimeException("HTTP " + code);
            }
            byte[] plain = crypto.open(body.toByteArray());
            if (plain == null) {
                throw new IOException("Antwort beschädigt");
            }
            return plain;
        } finally {
            try {
                if (out != null) {
                    out.close();
                }
                if (in != null) {
                    in.close();
                }
                if (hc != null) {
                    hc.close();
                }
            } catch (IOException e) {
            }
        }
    }

    private void error(String msg, Displayable next) {
        Alert a = new Alert("Fehler", msg, null, AlertType.ERROR);
        a.setTimeout(Alert.FOREVER);
        display.setCurrent(a, next == null ? menu : next);
    }

    // --- settings: URL/key from the JAR manifest unless changed on the phone, last places ---

    private void loadSettings() {
        baseUrl = trimSlash(prop("SW-Url"));
        key = prop("SW-Key");
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, true);
            if (rs.getNumRecords() >= 4) {
                String su = new String(rs.getRecord(1), "UTF-8");
                String sk = new String(rs.getRecord(2), "UTF-8");
                if (su.length() > 0) {
                    baseUrl = su;
                }
                if (sk.length() > 0) {
                    key = sk;
                }
                from = place(new String(rs.getRecord(3), "UTF-8"));
                to = place(new String(rs.getRecord(4), "UTF-8"));
            }
        } catch (Exception e) {
        } finally {
            close(rs);
        }
    }

    private void saveSettings() {
        RecordStore rs = null;
        try {
            rs = RecordStore.openRecordStore(STORE, true);
            String[] v = {
                baseUrl.equals(trimSlash(prop("SW-Url"))) ? "" : baseUrl,
                key.equals(prop("SW-Key")) ? "" : key,
                place(from), place(to)};
            for (int i = 0; i < v.length; i++) {
                byte[] b = Crypto.utf8(v[i]);
                if (rs.getNumRecords() > i) {
                    rs.setRecord(i + 1, b, 0, b.length);
                } else {
                    rs.addRecord(b, 0, b.length);
                }
            }
        } catch (Exception e) {
        } finally {
            close(rs);
        }
    }

    private String prop(String name) {
        String s = getAppProperty(name);
        return s == null ? "" : s.trim();
    }

    private static String place(String[] p) {
        return p == null ? "" : p[0] + "\t" + p[1] + "\t" + p[2];
    }

    private static String[] place(String s) {
        String[] f = split(s, '\t');
        return f.length == 3 ? f : null;
    }

    private static void close(RecordStore rs) {
        if (rs != null) {
            try {
                rs.closeRecordStore();
            } catch (Exception e) {
            }
        }
    }

    // --- helpers ------------------------------------------------------------------------------

    static String text(byte[] b) {
        return text(b, 0, b.length);
    }

    static String text(byte[] b, int off, int len) {
        try {
            return new String(b, off, len, "UTF-8");
        } catch (Exception e) {
            return new String(b, off, len);
        }
    }

    static String[] split(String s, char sep) {
        Vector parts = new Vector();
        int start = 0;
        for (int i = 0; i <= s.length(); i++) {
            if (i == s.length() || s.charAt(i) == sep) {
                parts.addElement(s.substring(start, i));
                start = i + 1;
            }
        }
        if (sep == '\n' && parts.size() > 0 && ((String) parts.lastElement()).length() == 0) {
            parts.removeElementAt(parts.size() - 1);
        }
        String[] out = new String[parts.size()];
        parts.copyInto(out);
        return out;
    }

    static String trimSlash(String s) {
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }
}
