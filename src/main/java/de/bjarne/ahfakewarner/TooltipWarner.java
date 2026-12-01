package de.bjarne.ahfakewarner;

import de.bjarne.ahfakewarner.collect.CollectionStore;
import de.bjarne.ahfakewarner.detect.AdminTextDetector;
import de.bjarne.ahfakewarner.detect.DetectionResult;
import de.bjarne.ahfakewarner.detect.IcedOutDetector;
import de.bjarne.ahfakewarner.detect.ItemCatalog;
import de.bjarne.ahfakewarner.detect.ItemFingerprint;
import de.bjarne.ahfakewarner.detect.SignatureDetector;
import de.bjarne.ahfakewarner.detect.SignatureVerdict;
import de.bjarne.ahfakewarner.detect.SpawnEggDetector;
import de.bjarne.ahfakewarner.extract.SignatureExtractor;
import de.bjarne.ahfakewarner.extract.SignatureExtractor.Signature;
import de.bjarne.ahfakewarner.reminder.AuctionTooltipParser;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Entscheidet anhand der Tooltip-Zeilen, welche Warnzeilen angehängt werden.
 * Enthält keinen Minecraft-Code und ist dadurch testbar.
 */
public final class TooltipWarner {

  // Die Schrift von 1.8.9 kann ⚠ nicht sicher darstellen
  private static final String WARNING_SYMBOL = "!";
  private static final String RED = "§c";
  private static final String ORANGE = "§6";
  private static final String GREEN = "§a";
  // F3+H: "minecraft:paper", "NBT: 2 tag(s)", "Durability: 12 / 59"
  private static final Pattern ADVANCED_LINE = Pattern.compile(
      "^(?:minecraft:[a-z0-9_]+|NBT: \\d+ tag\\(s\\)|Durability: \\d+ / \\d+)$");
  // Die Schrift von 1.8.9 kann ✔ nicht sicher darstellen
  private static final String CHECK_SYMBOL = "+";

  private final SignatureDetector detector;
  private final SignatureExtractor extractor;
  private final boolean icedOutCheck;
  private final boolean spawnEggCheck;
  private final boolean verifiedNote;
  private final boolean adminTextCheck;

  public TooltipWarner(List<String> whitelist, int threshold, String signaturePattern,
      boolean icedOutCheck) {
    this(whitelist, threshold, signaturePattern, icedOutCheck, true);
  }

  public TooltipWarner(List<String> whitelist, int threshold, String signaturePattern,
      boolean icedOutCheck, boolean spawnEggCheck) {
    this(whitelist, threshold, signaturePattern, icedOutCheck, spawnEggCheck, false);
  }

  /** @param verifiedNote grüne Zeile bei Items, die als echt gelten */
  public TooltipWarner(List<String> whitelist, int threshold, String signaturePattern,
      boolean icedOutCheck, boolean spawnEggCheck, boolean verifiedNote) {
    this(whitelist, threshold, signaturePattern, icedOutCheck, spawnEggCheck, verifiedNote, true);
  }

  /** @param adminTextCheck Admin-Texte ohne echte Signatur als Fälschung melden */
  public TooltipWarner(List<String> whitelist, int threshold, String signaturePattern,
      boolean icedOutCheck, boolean spawnEggCheck, boolean verifiedNote,
      boolean adminTextCheck) {
    this.detector = new SignatureDetector(whitelist, threshold);
    this.extractor = new SignatureExtractor(signaturePattern);
    this.icedOutCheck = icedOutCheck;
    this.spawnEggCheck = spawnEggCheck;
    this.verifiedNote = verifiedNote;
    this.adminTextCheck = adminTextCheck;
  }

  /**
   * Grüne Zeile, warum das Item als echt gilt. Nur aufrufen, wenn keine Warnung angezeigt wird.
   *
   * @param lines  Tooltip-Zeilen mit Farbcodes, Zeile 0 ist der Itemname
   * @param eggMob Mob im Spawn-Ei oder {@code null}
   * @return Leerzeile und grüne Zeile, oder leer, wenn es keinen Grund gibt (bzw. ausgeschaltet)
   */
  public List<String> verifiedLines(List<String> lines, String eggMob) {
    if (!this.verifiedNote) {
      return Collections.emptyList();
    }
    List<String> plain = new ArrayList<String>(lines.size());
    for (String line : lines) {
      plain.add(SignatureExtractor.stripFormatting(line));
    }

    String text = null;
    Optional<Signature> signature = this.extractor.extract(plain);
    if (signature.isPresent()
        && this.detector.detect(signature.get().name()).verdict() == SignatureVerdict.ECHT) {
      text = Texts.get("verified.signature", signature.get().name());
    } else if (this.icedOutCheck && IcedOutDetector.isIcedOut(plain)) {
      String enchantment = IcedOutDetector.enchantmentLine(plain);
      text = enchantment != null
          ? Texts.get("verified.icedOut", enchantment) : Texts.get("verified.icedOutNoName");
    } else if (this.spawnEggCheck
        && SpawnEggDetector.isMatchForMob(eggMob, AuctionTooltipParser.itemName(plain))) {
      text = Texts.get("verified.spawnEgg", eggMob);
    }

    if (text == null) {
      return Collections.emptyList();
    }
    return Arrays.asList("", GREEN + CHECK_SYMBOL + " " + text);
  }

  /**
   * @param lines           Tooltip-Zeilen mit Farbcodes, Zeile 0 ist der Itemname
   * @param hasEnchantments ob die Item-Daten eine Verzauberung enthalten
   * @return anzuhängende Zeilen (leer, wenn nichts auffällt)
   */
  public List<String> warningsFor(List<String> lines, boolean hasEnchantments) {
    return tooltipLines(this.findings(lines, hasEnchantments));
  }

  /** Warnzeilen (je eine Leerzeile davor) für den Tooltip. */
  public static List<String> tooltipLines(List<Finding> findings) {
    List<String> warnings = new ArrayList<String>(4);
    for (Finding finding : findings) {
      warnings.add("");
      warnings.add((finding.fake ? RED : ORANGE) + WARNING_SYMBOL + " " + finding.tooltipText);
    }
    return warnings;
  }

  /**
   * Auffälligkeiten mit Text für Tooltip und Chat.
   *
   * @param lines           Tooltip-Zeilen mit Farbcodes, Zeile 0 ist der Itemname
   * @param hasEnchantments ob die Item-Daten eine Verzauberung enthalten
   */
  public List<Finding> findings(List<String> lines, boolean hasEnchantments) {
    return this.findings(lines, hasEnchantments, null);
  }

  /**
   * Wie {@link #findings(List, boolean)}, zusätzlich mit dem Mob im Spawn-Ei.
   *
   * @param eggMob Mob im Spawn-Ei (z. B. "ghast") oder {@code null}, wenn es keins ist
   */
  public List<Finding> findings(List<String> lines, boolean hasEnchantments, String eggMob) {
    List<String> plain = new ArrayList<String>(lines.size());
    for (String line : lines) {
      plain.add(SignatureExtractor.stripFormatting(line));
    }
    String itemName = AuctionTooltipParser.itemName(plain);

    List<Finding> findings = new ArrayList<Finding>(2);
    Optional<Signature> signature = this.extractor.extract(plain);
    boolean signedByAdmin = false;
    if (signature.isPresent()) {
      DetectionResult result = this.detector.detect(signature.get().name());
      // GrieferGames signiert einige echte Items selbst (z. B. Galaxy Farbe)
      signedByAdmin = result.verdict() == SignatureVerdict.ECHT
          || "GrieferGames".equals(signature.get().name());
      if (result.verdict().isWarning()) {
        String text = Texts.get(result.verdict() == SignatureVerdict.FAKE
            ? "warning.fake" : "warning.suspect", result.matchedName());
        findings.add(new Finding(true, text,
            itemName + '|' + signature.get().name() + '|' + signature.get().date(),
            Texts.get("warning.chat", itemName, signature.get().name())));
      }
    }

    if (this.icedOutCheck && IcedOutDetector.isFake(plain, hasEnchantments)) {
      findings.add(new Finding(true, Texts.get("warning.icedOut"), "icedout|" + itemName,
          Texts.get("warning.chatIcedOut", itemName)));
    }

    // Aufbau wie ein Admin-Item, passt aber nicht (wie forgery() im LabyMod-4-Addon)
    String forgery = this.adminTextCheck
        ? forgery(plain, itemName, signature.isPresent(), signedByAdmin) : null;
    if (forgery != null) {
      findings.add(new Finding(true, forgery, "admintext|" + itemName,
          Texts.get("warning.chatAdminText", itemName)));
    }

    // Orange statt rot: Name nennt ein anderes Mob als im Ei steckt
    if (this.spawnEggCheck && SpawnEggDetector.isMismatchForMob(eggMob, itemName)) {
      findings.add(new Finding(false, Texts.get("warning.spawnEgg", eggMob),
          "spawnegg|" + itemName, Texts.get("warning.chatSpawnEgg", itemName, eggMob)));
    }
    if (CollectionStore.enabled() && AuctionTooltipParser.isAuction(plain)) {
      List<String> fixed = withoutAdvancedLines(plain);
      if (!fixed.isEmpty()) {
        fixed.set(0, itemName);
      }
      String signer = signature.isPresent() ? signature.get().name() : null;
      CollectionStore.record(ItemFingerprint.of(fixed, "", signer,
          !findings.isEmpty() ? "WARNUNG" : signer == null ? "KEINE_SIGNATUR" : "OK"));
    }
    return findings;
  }

  /**
   * Fälschung am Aufbau: Code über der Signatur, Name passt nicht zum Katalog echter Items,
   * Admin-Text ohne echte Signatur.
   *
   * @return Warntext oder {@code null}, wenn nichts auffällt
   */
  private static String forgery(List<String> plain, String itemName, boolean signed,
      boolean signedByAdmin) {
    if (ItemFingerprint.enchantmentInName(plain)) {
      return Texts.get("warning.enchantInName");
    }
    if (ItemFingerprint.signatureInName(plain)) {
      return Texts.get("warning.signatureInName");
    }
    if (signed && ItemFingerprint.codeAboveSignature(plain)) {
      return Texts.get("warning.codeAbove");
    }

    List<String> description = ItemFingerprint.of(withoutAdvancedLines(plain), "", null, "")
        .description();
    String expected = ItemCatalog.expectedName(ItemFingerprint.catalogKey(description));
    // itemName ohne die F3+H-Nummer, sonst passt kein Name zum Katalog
    if (expected != null
        && !ItemFingerprint.nameKey(expected).equals(ItemFingerprint.nameKey(itemName))) {
      return Texts.get("warning.titleMismatch", expected);
    }

    if (AdminTextDetector.isFake(description, signedByAdmin)) {
      return Texts.get("warning.adminText");
    }
    // Name wie ein echtes Admin-Item, aber ohne Admin-Signatur (z. B. Fälschung ohne Beschreibung)
    boolean knownName = ItemCatalog.isKnownName(ItemFingerprint.nameKey(itemName));
    return knownName && !signedByAdmin ? Texts.get("warning.catalogName") : null;
  }

  // Zusatzzeilen der erweiterten Tooltips (F3+H) gehören nicht zur festen Beschreibung
  private static List<String> withoutAdvancedLines(List<String> plain) {
    List<String> kept = new ArrayList<String>(plain.size());
    for (String line : plain) {
      if (!ADVANCED_LINE.matcher(line).matches()) {
        kept.add(line);
      }
    }
    return kept;
  }

  /** Eine Auffälligkeit eines Items. */
  public static final class Finding {

    /** Rote Fälschung (Signatur, Iced Out); sonst orange (falsch benanntes Spawn-Ei). */
    public final boolean fake;
    /** Warnzeile im Tooltip (ohne Farbe und Symbol). */
    public final String tooltipText;
    /** Kennung, damit pro Item nur einmal im Chat gewarnt wird. */
    public final String chatKey;
    /** Text der Chat-Warnung. */
    public final String chatText;

    Finding(boolean fake, String tooltipText, String chatKey, String chatText) {
      this.fake = fake;
      this.tooltipText = tooltipText;
      this.chatKey = chatKey;
      this.chatText = chatText;
    }
  }

  /** Ob das Item auffällt (für den roten Slot-Rahmen). */
  public boolean isWarning(List<String> lines, boolean hasEnchantments) {
    return !this.warningsFor(lines, hasEnchantments).isEmpty();
  }
}
