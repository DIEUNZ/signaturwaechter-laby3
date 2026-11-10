package de.bjarne.ahfakewarner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class AddonSettingsTest {

  @Test
  void standardIstAbgegrieftHD() {
    AddonSettings settings = new AddonSettings();
    assertEquals(Collections.singletonList("AbgegrieftHD"), settings.whitelistNames());
    assertEquals(2, settings.threshold);
  }

  @Test
  void whitelistMitVerschiedenenTrennern() {
    AddonSettings settings = new AddonSettings();
    settings.whitelist = " AbgegrieftHD, Notch;Steve  Alex ,";
    assertEquals(Arrays.asList("AbgegrieftHD", "Notch", "Steve", "Alex"),
        settings.whitelistNames());
  }

  @Test
  void leereWhitelistPrueftKeineSignatur() {
    AddonSettings settings = new AddonSettings();
    settings.whitelist = "  ";
    assertTrue(settings.whitelistNames().isEmpty());
    assertFalse(settings.createWarner().isWarning(
        Arrays.asList("Perk", "Signiert von AbgegriefHD am 01.06.2026"), false));
  }

  @Test
  void ausgeschaltetGibtKeinePruefung() {
    AddonSettings settings = new AddonSettings();
    settings.enabled = false;
    assertNull(settings.createWarner());
  }

  @Test
  void schwellwertWirdBegrenzt() {
    assertEquals(0, AddonSettings.clampThreshold(-3));
    assertEquals(4, AddonSettings.clampThreshold(9));
    assertEquals(3, AddonSettings.clampThreshold(3));
  }

  @Test
  void schwellwertWirktAufPruefung() {
    AddonSettings settings = new AddonSettings();
    settings.threshold = 0;
    // Ein fehlender Buchstabe ist bei 0 kein Verdacht mehr
    assertFalse(settings.createWarner().isWarning(
        Arrays.asList("Perk", "Signiert von AbgegriefHD am 01.06.2026"), false));
  }

  @Test
  void erinnerungstonUndLautstaerke() {
    AddonSettings settings = new AddonSettings();
    assertEquals(AddonSettings.ReminderSound.PLING, settings.reminderSound);
    assertEquals(100, settings.reminderVolume);
    assertEquals("note.pling", AddonSettings.ReminderSound.PLING.sound);
    assertEquals("random.orb", AddonSettings.ReminderSound.XP.sound);
    assertEquals("random.levelup", AddonSettings.ReminderSound.LEVELUP.sound);
    assertEquals("mob.villager.yes", AddonSettings.ReminderSound.VILLAGER.sound);
    assertNull(AddonSettings.ReminderSound.OFF.sound);
    assertEquals(0, AddonSettings.clampVolume(-5));
    assertEquals(100, AddonSettings.clampVolume(150));
  }

  @Test
  void tonnamenInBeidenSprachen() {
    assertEquals("Erfahrungskugel", AddonSettings.ReminderSound.XP.toString());
    assertEquals("Kein Ton", AddonSettings.ReminderSound.OFF.toString());
    Texts.setLanguage(Texts.Language.ENGLISH);
    try {
      assertEquals("Experience orb", AddonSettings.ReminderSound.XP.toString());
      assertEquals("No sound", AddonSettings.ReminderSound.OFF.toString());
    } finally {
      Texts.setLanguage(Texts.Language.GERMAN);
    }
  }
}
