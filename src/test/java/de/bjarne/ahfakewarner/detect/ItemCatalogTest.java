package de.bjarne.ahfakewarner.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ItemCatalogTest {

  private static String expectedFor(List<String> lines) {
    return ItemCatalog.expectedName(
        ItemFingerprint.catalogKey(ItemFingerprint.of(lines, "", null, "").description()));
  }

  @Test
  void renamedClanItemIsRecognized() {
    List<String> fake = Arrays.asList("Custom-Prefix (Prinzessin)", "Protection I", "",
        "Du erhältst +1 Clanmitglieder (Rechtsklick)", "Signiert von AbgegrieftHD am 13.09.2019",
        "MH0M3YIS70pzVsQ1", "Vergibt ein weiteres Clan-Mitglied! (Rechtsklick)", "░░░");
    assertEquals("+# Clanmitglied", expectedFor(fake));
  }

  @Test
  void renamedEnderchestItemIsRecognized() {
    List<String> fake = Arrays.asList("+1 Seite in /showcase Item", "",
        "Vergrößert deine Enderchest um eine weitere Zeile!", "░░░");
    assertEquals("Enderchest Upgrade", expectedFor(fake));
  }

  @Test
  void realNamesWithNumbersMatchTheCatalog() {
    assertEquals(ItemFingerprint.nameKey("+1 Clanmitglied"), "+# Clanmitglied");
    assertEquals(ItemFingerprint.nameKey("+5 Clanmitglied"), "+# Clanmitglied");
  }

  @Test
  void unknownDescriptionHasNoExpectedName() {
    assertTrue(expectedFor(Arrays.asList("Irgendein Item", "Ganz neuer Text", "░")) == null);
  }

  @Test
  void knownAdminNamesAreRecognized() {
    assertTrue(ItemCatalog.isKnownName(ItemFingerprint.nameKey("2 Sommer-Kisten")));
    assertFalse(ItemCatalog.isKnownName(ItemFingerprint.nameKey("Diamantschwert")));
  }

  @Test
  void singularAndPluralNamesAreTheSameItem() {
    assertEquals(ItemFingerprint.nameKey("1 Vote-Kiste"), ItemFingerprint.nameKey("# Vote-Kisten"));
    assertEquals(ItemFingerprint.nameKey("7 Sommer-Kisten"),
        ItemFingerprint.nameKey("# Sommer-Kisten"));
  }

  @Test
  void enchantmentInsideItemNameIsDetected() {
    assertTrue(ItemFingerprint.enchantmentInName(
        Arrays.asList("Schärfe enchantment.level.50", "░")));
    assertFalse(ItemFingerprint.enchantmentInName(
        Arrays.asList("Schwert", "Schärfe enchantment.level.5")));
  }

  @Test
  void signatureInsideItemNameIsDetected() {
    assertTrue(ItemFingerprint.signatureInName(Arrays.asList(
        "Supreme-Rang (Item) Signiert von AbgegrieftHD am 23.05.2024", "░░░")));
    assertFalse(ItemFingerprint.signatureInName(Arrays.asList("Supreme-Rang (Item)", "Text",
        "Signiert von AbgegrieftHD am 23.05.2024")));
  }

  @Test
  void codeAboveSignatureIsDetected() {
    assertTrue(ItemFingerprint.codeAboveSignature(Arrays.asList("Item", "Text",
        "MH0M3YIS70pzVsQ1", "Signiert von AbgegrieftHD am 13.09.2019")));
    assertFalse(ItemFingerprint.codeAboveSignature(Arrays.asList("Item", "Text",
        "Signiert von AbgegrieftHD am 13.09.2019", "MH0M3YIS70pzVsQ1")));
    assertFalse(ItemFingerprint.codeAboveSignature(Arrays.asList("Item", "Haltbarkeitsstufe",
        "Signiert von AbgegrieftHD am 13.09.2019")));
  }
}
