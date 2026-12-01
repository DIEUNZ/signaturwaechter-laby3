package de.bjarne.ahfakewarner.collect;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.bjarne.ahfakewarner.detect.ItemFingerprint;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Sammelmodus (/aht sammeln): schreibt die Fingerabdrücke gesehener Auktions-Items in eine Datei
 * im Spielordner, damit echte Admin-Items und Fälschungen verglichen werden können.
 * Die Datei bleibt lokal, es wird nichts gesendet. Geschrieben wird in einem eigenen Thread.
 */
public final class CollectionStore {

  private static final File FILE = new File("ah-fake-warner-sammlung.jsonl");
  private static final int MAX_ENTRIES = 5_000;

  private static final Set<String> KNOWN = ConcurrentHashMap.newKeySet();
  private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(
      new ThreadFactory() {
        @Override
        public Thread newThread(Runnable runnable) {
          Thread thread = new Thread(runnable, "ah-fake-warner-collect");
          thread.setDaemon(true);
          return thread;
        }
      });

  private static volatile boolean enabled;

  private CollectionStore() {
  }

  public static boolean enabled() {
    return enabled;
  }

  /** Schaltet den Sammelmodus um und gibt den neuen Zustand zurück. */
  public static boolean toggle() {
    enabled = !enabled;
    return enabled;
  }

  public static File file() {
    return FILE.getAbsoluteFile();
  }

  /** Merkt sich das Item, falls es noch nicht in der Sammlung ist. */
  public static void record(ItemFingerprint fingerprint) {
    if (!enabled || KNOWN.size() >= MAX_ENTRIES || !KNOWN.add(fingerprint.key())) {
      return;
    }
    JsonObject json = new JsonObject();
    json.addProperty("name", fingerprint.name());
    json.addProperty("material", fingerprint.material());
    JsonArray description = new JsonArray();
    for (String line : fingerprint.description()) {
      description.add(new com.google.gson.JsonPrimitive(line));
    }
    json.add("description", description);
    json.addProperty("signer", fingerprint.signer());
    json.addProperty("verdict", fingerprint.verdict());
    final byte[] line = (json + System.lineSeparator()).getBytes(StandardCharsets.UTF_8);

    WRITER.execute(new Runnable() {
      @Override
      public void run() {
        try {
          Files.write(file().toPath(), line, StandardOpenOption.CREATE,
              StandardOpenOption.APPEND);
        } catch (IOException ignored) {
          // Sammlung ist optional: bei Schreibfehlern still weitermachen
        }
      }
    });
  }
}
