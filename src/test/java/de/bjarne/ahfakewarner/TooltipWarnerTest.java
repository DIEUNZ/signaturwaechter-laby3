package de.bjarne.ahfakewarner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.bjarne.ahfakewarner.extract.SignatureExtractor;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class TooltipWarnerTest {

  private final TooltipWarner warner = new TooltipWarner(
      Collections.singletonList("AbgegrieftHD"), 2, SignatureExtractor.DEFAULT_PATTERN, true);

  @Test
  void echteSignaturBleibtOhneWarnung() {
    // Lore-Zeilen kommen in 1.8.9 mit §5§o-Präfix aus getTooltip
    List<String> lines = Arrays.asList("§f+1 Clan-Home (Item)",
        "§5§o§7Signiert von §aAbgegrieftHD §7am §e01.06.2026");
    assertTrue(this.warner.warningsFor(lines, false).isEmpty());
  }

  @Test
  void gefaelschteSignaturWirdRotMarkiert() {
    List<String> lines = Arrays.asList("§fFrost-Schrift",
        "§5§oSigniert von AbgegriefHD am 24.10.2026");
    // Frost-Schrift ist ein echter Admin-Name: ohne echte Signatur kommt die Namens-Warnung dazu
    assertEquals(Arrays.asList("", "§c! Mögliche Fälschung - ähnlich zu AbgegrieftHD",
        "", "§c! FÄLSCHUNG - Name eines Admin-Items ohne echte Signatur"),
        this.warner.warningsFor(lines, false));
  }

  @Test
  void homoglyphIstFaelschung() {
    List<String> lines = Arrays.asList("Perk", "Signiert von AbgegrIeftHD am 01.06.2026");
    assertEquals(Arrays.asList("", "§c! FÄLSCHUNG - imitiert AbgegrieftHD"),
        this.warner.warningsFor(lines, false));
  }

  @Test
  void icedOutOhneVerzauberung() {
    List<String> lines = Arrays.asList("§o*Iced Out* Schaf", "§5§oDu erhältst ein Spawnei");
    assertEquals(Arrays.asList("", "§c! FÄLSCHUNG - Iced Out ohne Verzauberung"),
        this.warner.warningsFor(lines, false));
    assertTrue(this.warner.warningsFor(lines, true).isEmpty());
  }

  @Test
  void icedOutPruefungAbschaltbar() {
    TooltipWarner off = new TooltipWarner(
        Collections.singletonList("AbgegrieftHD"), 2, SignatureExtractor.DEFAULT_PATTERN, false);
    assertTrue(off.warningsFor(Arrays.asList("*Iced Out* Schaf"), false).isEmpty());
  }

  @Test
  void falschBenanntesSpawnEiOrange() {
    // Ghast-Ei (1.8.9: Schadenswert 56), das "Erschaffe skelett" heißt; Name mit F3+H-ID
    List<String> lines = Arrays.asList("§fErschaffe skelett (#0383/56)");
    List<TooltipWarner.Finding> findings = this.warner.findings(lines, false, "ghast");
    assertEquals(1, findings.size());
    assertEquals(false, findings.get(0).fake);
    assertEquals("Erschaffe skelett: Das Ei enthält ein anderes Mob (ghast)",
        findings.get(0).chatText);
    assertEquals(Arrays.asList("", "§6! ACHTUNG - das Ei enthält ein anderes Mob (ghast)"),
        TooltipWarner.tooltipLines(findings));
  }

  @Test
  void passendesSpawnEiUndAbschaltbar() {
    assertTrue(this.warner.findings(Arrays.asList("Erschaffe Ghast"), false, "ghast").isEmpty());
    assertTrue(this.warner.findings(Arrays.asList("Erschaffe skelett"), false, null).isEmpty());
    TooltipWarner off = new TooltipWarner(Collections.singletonList("AbgegrieftHD"), 2,
        SignatureExtractor.DEFAULT_PATTERN, true, false);
    assertTrue(off.findings(Arrays.asList("Erschaffe skelett"), false, "ghast").isEmpty());
  }

  private final TooltipWarner verifying = new TooltipWarner(
      Collections.singletonList("AbgegrieftHD"), 2, SignatureExtractor.DEFAULT_PATTERN, true, true,
      true);

  @Test
  void echteSignaturGruen() {
    assertEquals(Arrays.asList("", "§a+ Echt - signiert von AbgegrieftHD"),
        this.verifying.verifiedLines(Arrays.asList("§fPerk",
            "§5§o§7Signiert von §aAbgegrieftHD §7am §e01.06.2026"), null));
  }

  @Test
  void icedOutMitVerzauberungGruen() {
    assertEquals(Arrays.asList("", "§a+ Echt - Iced Out mit Verzauberung (Luck of the Sea I)"),
        this.verifying.verifiedLines(Arrays.asList("§b*Iced Out* Lohenei",
            "§7Luck of the Sea I"), "blaze"));
    // Verzauberung versteckt (HideFlags): ohne Namen
    assertEquals(Arrays.asList("", "§a+ Echt - Iced Out mit Verzauberung"),
        this.verifying.verifiedLines(Arrays.asList("*Iced Out* Schaf"), null));
  }

  @Test
  void passendesSpawnEiGruenAuchMitF3H() {
    assertEquals(Arrays.asList("", "§a+ Echt - Name passt zum Mob (ghast)"),
        this.verifying.verifiedLines(Arrays.asList("§oErschaffe Ghast§r (#0383/56)"), "ghast"));
  }

  @Test
  void keinGrundOderAbgeschaltet() {
    // Fremder Signierer, normales Item, Ei mit zwei Mobs im Namen
    assertTrue(this.verifying.verifiedLines(Arrays.asList("Perk",
        "Signiert von Steve am 01.06.2026"), null).isEmpty());
    assertTrue(this.verifying.verifiedLines(Arrays.asList("Stein"), null).isEmpty());
    assertTrue(this.verifying.verifiedLines(Arrays.asList("Ghast oder Skelett"), "ghast")
        .isEmpty());
    // Standard der bisherigen Konstruktoren und Einstellung aus
    assertTrue(this.warner.verifiedLines(Arrays.asList("Perk",
        "Signiert von AbgegrieftHD am 01.06.2026"), null).isEmpty());
  }

  @Test
  void echtZeileAufEnglisch() {
    Texts.setLanguage(Texts.Language.ENGLISH);
    try {
      assertEquals(Arrays.asList("", "§a+ Genuine - name matches the mob (ghast)"),
          this.verifying.verifiedLines(Arrays.asList("Erschaffe Ghast"), "ghast"));
    } finally {
      Texts.setLanguage(Texts.Language.GERMAN);
    }
  }

  // Admin-Item im Auktionshaus, wie getTooltip es in 1.8.9 liefert (Lore mit §5§o)
  private static List<String> adminItem(String signatureLine) {
    return Arrays.asList("§fGalaxy-Farbe (#0351/4)",
        "§5§o",
        "§5§o§7Du erhältst die Galaxy Farbe! (Klicken)",
        signatureLine,
        "§5§o§d1iD_j0cFiO_jxGswCf",
        "§5§o§8░░░░░░░░░░░░░░░░",
        "§5§o§6$ §8| §7Aktuelles Gebot:",
        "§5§o§61$");
  }

  @Test
  void adminTextOhneSignaturIstRot() {
    List<String> lines = adminItem("§5§o");
    assertEquals(Arrays.asList("", "§c! FÄLSCHUNG - Admin-Text ohne echte Signatur"),
        this.warner.warningsFor(lines, false));
    assertEquals("Galaxy-Farbe: Text oder Aufbau passen nicht zu einem echten Admin-Item",
        this.warner.findings(lines, false).get(0).chatText);
  }

  @Test
  void adminTextMitEchterSignaturIstGruen() {
    List<String> lines = adminItem("§5§o§7Signiert von §aAbgegrieftHD §7am §e01.06.2026");
    assertTrue(this.verifying.findings(lines, false).isEmpty());
    assertEquals(Arrays.asList("", "§a+ Echt - signiert von AbgegrieftHD"),
        this.verifying.verifiedLines(lines, null));
  }

  @Test
  void adminTextMitFremdemSigniererZweiWarnungen() {
    // Gefälschte Signatur: Signaturwarnung und Admin-Text-Warnung (wie im LabyMod-4-Addon)
    assertEquals(Arrays.asList("", "§c! Mögliche Fälschung - ähnlich zu AbgegrieftHD",
        "", "§c! FÄLSCHUNG - Admin-Text ohne echte Signatur"),
        this.warner.warningsFor(adminItem("§5§o§7Signiert von §aAbgegriefHD §7am §e24.10.2026"),
            false));
    // Ganz anderer Signierer: nur die Admin-Text-Warnung
    assertEquals(Arrays.asList("", "§c! FÄLSCHUNG - Admin-Text ohne echte Signatur"),
        this.warner.warningsFor(adminItem("§5§o§7Signiert von §aSteve §7am §e24.10.2026"),
            false));
  }

  @Test
  void signaturOderVerzauberungImNamenIstRot() {
    assertEquals(Arrays.asList("", "§c! FÄLSCHUNG - Signatur steht im Itemnamen"),
        this.warner.warningsFor(Arrays.asList(
            "§6Supreme-Rang (Item) §7Signiert von §aAbgegrieftHD §7am §e23.05.2024 (#0339)",
            "§5§oText"), false));
    // Verzauberung wird zuerst geprüft (Reihenfolge wie im LabyMod-4-Addon)
    assertEquals(Arrays.asList("", "§c! FÄLSCHUNG - Verzauberung steht im Itemnamen"),
        this.warner.warningsFor(Arrays.asList(
            "§bSchwert §7Schärfe enchantment.level.50 Signiert von Steve", "§5§oText"), false));
  }

  @Test
  void normaleItemsOhneSignaturUndAbschaltbar() {
    assertTrue(this.warner.warningsFor(Arrays.asList("§6SUPREME-Rang",
        "§5§oDauer: 12 Monate", "§5§oNur für kurze Zeit im Shop!"), false).isEmpty());
    TooltipWarner off = new TooltipWarner(Collections.singletonList("AbgegrieftHD"), 2,
        SignatureExtractor.DEFAULT_PATTERN, true, true, true, false);
    assertTrue(off.warningsFor(adminItem("§5§o"), false).isEmpty());
  }

  // Umbenanntes Clan-Item mit echter Signatur (Beispiel aus dem LabyMod-4-Addon), F3+H an
  private static final List<String> RENAMED = Arrays.asList(
      "§dCustom-Prefix (Prinzessin) (#0399)", "§7Protection I", "§5§o",
      "§5§o§7Du erhältst +1 Clanmitglieder (Rechtsklick)",
      "§5§o§7Signiert von §aAbgegrieftHD §7am §e13.09.2019", "§5§o§dMH0M3YIS70pzVsQ1",
      "§5§o§7Vergibt ein weiteres Clan-Mitglied! (Rechtsklick)", "§5§o§8░░░",
      "§8minecraft:nether_star", "§8NBT: 3 tag(s)");

  @Test
  void umbenanntesAdminItemNenntEchtenNamen() {
    assertEquals(Arrays.asList("", "§c! FÄLSCHUNG - das echte Item heißt \"+# Clanmitglied\""),
        this.verifying.warningsFor(RENAMED, true));
    // Keine grüne Zeile, obwohl die Signatur echt ist
    assertTrue(!this.verifying.findings(RENAMED, true).isEmpty());
  }

  @Test
  void echterNameMitAndererZahlPasst() {
    List<String> real = new java.util.ArrayList<String>(RENAMED);
    real.set(0, "§d+5 Clanmitglied (#0399)");
    assertTrue(this.verifying.warningsFor(real, true).isEmpty());
  }

  @Test
  void katalogAuchAusserhalbDesAuktionshausesMitF3H() {
    // Ohne Trennstrich und Auktionsangaben folgen direkt die F3+H-Zeilen
    assertEquals(Arrays.asList("", "§c! FÄLSCHUNG - das echte Item heißt \"Enderchest Upgrade\""),
        this.warner.warningsFor(Arrays.asList("+1 Seite in /showcase Item (#0130)", "",
            "Vergrößert deine Enderchest um eine weitere Zeile!", "minecraft:ender_chest",
            "NBT: 2 tag(s)"), false));
  }

  @Test
  void codeUeberDerSignaturIstFaelschung() {
    assertEquals(Arrays.asList("", "§c! FÄLSCHUNG - Code steht über der Signatur"),
        this.warner.warningsFor(Arrays.asList("Perk", "Ein Text", "MH0M3YIS70pzVsQ1",
            "Signiert von AbgegrieftHD am 13.09.2019"), false));
  }

  @Test
  void grieferGamesGiltBeiAdminTextAlsEcht() {
    assertTrue(this.warner.warningsFor(adminItem(
        "§5§o§7Signiert von §aGrieferGames §7am §e01.06.2026"), false).isEmpty());
  }
}
