package openmsme.prc.app;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;

import openmsme.prc.domain.Register;
import openmsme.prc.domain.RuleProfiles;

/**
 * PRC Board-Exam Mock &amp; Readiness Platform: delivers timed board-format mock
 * papers from the review centre's own question bank, scores them under the
 * centre's own PRC rule profile — weighted general average and no-grade-below
 * floor — and reports per-subject diagnostics with a readiness index that is
 * arithmetic, not a pass probability.
 *
 * <p>Serves a small web interface on the loopback address and keeps everything
 * in local files. Makes no outbound network connection.
 *
 * <pre>java -jar prc-board-exam-mock-pass-probability.jar [-addr 127.0.0.1:8080]
 *     [-data ./prc-board-exam-mock-pass-probability-data.json]
 *     [-rules ./prc-rule-profiles.json] [-bank ./prc-question-bank.json]</pre>
 */
public final class Main {

    private static final String SEED = "/data/rule-profiles.json";

    private Main() {
    }

    public static void main(String[] args) {
        String addr = "127.0.0.1:8080";
        String data = "./prc-board-exam-mock-pass-probability-data.json";
        String rules = "./prc-rule-profiles.json";
        String bank = "./prc-question-bank.json";
        for (int i = 0; i < args.length; i++) {
            String a = args[i].replaceFirst("^--", "-");
            boolean valued = a.equals("-addr") || a.equals("-data") || a.equals("-rules") || a.equals("-bank");
            if (valued && i + 1 < args.length) {
                String v = args[++i];
                switch (a) {
                    case "-addr" -> addr = v;
                    case "-data" -> data = v;
                    case "-rules" -> rules = v;
                    default -> bank = v;
                }
            } else if (a.equals("-h") || a.equals("-help")) {
                System.out.println("usage: java -jar prc-board-exam-mock-pass-probability.jar"
                        + " [-addr host:port] [-data file.json] [-rules file.json] [-bank file.json]");
                return;
            } else {
                System.err.println("unknown argument " + args[i] + " (try -help)");
                System.exit(2);
            }
        }
        try {
            int colon = addr.lastIndexOf(':');
            if (colon < 0) {
                throw new IllegalArgumentException("-addr must be host:port, e.g. 127.0.0.1:8080");
            }
            InetSocketAddress socket = new InetSocketAddress(addr.substring(0, colon),
                    Integer.parseInt(addr.substring(colon + 1)));
            Path rulesPath = Path.of(rules).toAbsolutePath().normalize();
            boolean seeded = seedRules(rulesPath);
            Store<RuleProfiles> ruleStore = Store.open(rulesPath, Codec::profiles, Codec::profiles,
                    new RuleProfiles());
            Store<Register> dataStore = Store.open(Path.of(data), Codec::register, Codec::register,
                    new Register());
            Path bankPath = Path.of(bank).toAbsolutePath().normalize();
            Server server = new Server(ruleStore, dataStore, bankPath, Clock.systemDefaultZone(), socket);
            server.start();
            InetSocketAddress bound = server.address();
            System.out.println("PRC Board-Exam Mock & Readiness Platform");
            System.out.println("  open       http://" + bound.getHostString() + ":" + bound.getPort() + "/");
            System.out.println("  rule file  " + rulesPath + (seeded ? "  (just written — edit it)" : ""));
            System.out.println("  data file  " + dataStore.path() + "  (candidate names and scores)");
            System.out.println("  bank file  " + bankPath + "  (" + server.bank().size() + " items loaded)");
            System.out.println("  offline    nothing is sent anywhere; stop with Ctrl-C");
            if (server.bank().size() == 0) {
                System.out.println("  note       no question bank loaded: deliver no papers until you import"
                        + " your own, or enter subject ratings by hand");
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("prc-board-exam-mock-pass-probability: " + e.getMessage());
            System.exit(1);
        }
    }

    /** Writes the shipped rule profile file on first run so the centre can edit it. */
    private static boolean seedRules(Path path) throws IOException {
        if (Files.exists(path)) {
            return false;
        }
        try (InputStream in = Main.class.getResourceAsStream(SEED)) {
            if (in == null) {
                return false;
            }
            Path dir = path.getParent();
            if (dir != null) {
                Files.createDirectories(dir);
            }
            Files.writeString(path, new String(in.readAllBytes(), StandardCharsets.UTF_8),
                    StandardCharsets.UTF_8);
            return true;
        }
    }
}
