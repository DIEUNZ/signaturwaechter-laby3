package de.bjarne.ahfakewarner.hook;

import java.lang.reflect.Method;

/**
 * Spielt Töne mit Lautstärke ab. LabyMods playSound kennt nur die Tonhöhe (Lautstärke fest
 * 0,25), daher hängt der Transformer an {@code PositionedSoundRecord} eine statische Methode
 * {@code ahfw$play(String, float)}, die hier per Reflexion aufgerufen wird.
 */
public final class SoundHook {

  private static volatile String className;
  private static Method play;
  private static boolean errorLogged;

  private SoundHook() {
  }

  /** Vom Transformer gesetzt: Klassenname von PositionedSoundRecord, wie das Spiel ihn lädt. */
  public static void markInstalled(String name) {
    className = name;
  }

  /**
   * @param sound  Name des Tons in 1.8.9, z. B. "note.pling"
   * @param volume Lautstärke von 0 bis 1
   * @return {@code false}, wenn der Eingriff fehlt oder fehlschlägt
   */
  public static boolean play(String sound, float volume) {
    try {
      if (play == null) {
        if (className == null) {
          return false;
        }
        play = Class.forName(className, false, SoundHook.class.getClassLoader())
            .getMethod("ahfw$play", String.class, float.class);
      }
      play.invoke(null, sound, volume);
      return true;
    } catch (Throwable throwable) {
      if (!errorLogged) {
        errorLogged = true;
        System.err.println("[AH-Fake-Warner] Ton mit Lautstärke nicht verfügbar");
        throwable.printStackTrace();
      }
      return false;
    }
  }
}
