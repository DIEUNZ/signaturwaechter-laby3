package de.bjarne.ahfakewarner.detect;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class AdminTextDetectorTest {

  @Test
  void fakeColorWithOtherSignerIsFake() {
    assertTrue(AdminTextDetector.isFake(
        Arrays.asList("Du erhältst die Galaxy Farbe! (Klicken)"), false));
  }

  @Test
  void fakeChestsWithoutAmountAreFake() {
    assertTrue(AdminTextDetector.isFake(
        Arrays.asList("Aktiviert die Kisten per Rechtsklick!"), false));
  }

  @Test
  void realItemWithAdminSignatureIsFine() {
    assertFalse(AdminTextDetector.isFake(
        Arrays.asList("Du erhältst die Frost-Schrift! (Klicken)"), true));
  }

  @Test
  void clanItemsAreRecognized() {
    assertTrue(AdminTextDetector.looksLikeAdminItem(
        Arrays.asList("Du erhältst +1 Clanmitglieder (Rechtsklick)")));
    assertTrue(AdminTextDetector.looksLikeAdminItem(
        Arrays.asList("Aktiviert +1 weiteres Clan-Home per Rechtsklick!")));
    assertTrue(AdminTextDetector.looksLikeAdminItem(
        Arrays.asList("Vergibt ein Farbrecht! (Rechtsklick)")));
    assertTrue(AdminTextDetector.looksLikeAdminItem(
        Arrays.asList("Du erhältst direkt den Supreme-Rang (Klicken)")));
  }

  @Test
  void normalUnsignedItemsAreIgnored() {
    assertFalse(AdminTextDetector.isFake(
        Arrays.asList("Dauer: 12 Monate", "Nur für kurze Zeit im Shop!"), false));
    assertFalse(AdminTextDetector.isFake(
        Arrays.asList("Du erhältst 100 Kristalle oder doch nicht?"), false));
    assertFalse(AdminTextDetector.isFake(
        Arrays.asList("Du erhältst einen zufälligen GrieferGames Team Kopf."), false));
  }
}
