package de.bjarne.ahfakewarner;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.bjarne.ahfakewarner.hook.ChatOutput;
import de.bjarne.ahfakewarner.hook.KeyHook;
import de.bjarne.ahfakewarner.hook.SlotHook;
import de.bjarne.ahfakewarner.hook.SoundHook;
import de.bjarne.ahfakewarner.hook.TooltipHook;
import de.bjarne.ahfakewarner.reminder.ReminderService;
import java.lang.reflect.Method;
import java.util.List;
import net.labymod.api.LabyModAddon;
import net.labymod.api.events.MessageSendEvent;
import de.bjarne.ahfakewarner.collect.CollectionStore;
import de.bjarne.ahfakewarner.extract.SignatureExtractor;
import net.labymod.api.events.RenderIngameOverlayEvent;
import net.labymod.gui.elements.DropDownMenu;
import net.labymod.main.lang.LanguageManager;
import net.labymod.core.LabyModCore;
import net.labymod.main.LabyMod;
import net.labymod.settings.elements.BooleanElement;
import net.labymod.settings.elements.ControlElement.IconData;
import net.labymod.settings.elements.DropDownElement;
import net.labymod.settings.elements.HeaderElement;
import net.labymod.settings.elements.KeyElement;
import net.labymod.settings.elements.SettingsElement;
import net.labymod.settings.elements.SliderElement;
import net.labymod.settings.elements.StringElement;
import net.labymod.utils.Consumer;
import net.labymod.utils.Material;
import org.lwjgl.input.Keyboard;

/**
 * Einstiegspunkt des LabyMod-3-Addons.
 *
 * Die Warnungen und die Timer-Taste laufen über die ASM-Eingriffe in {@code ItemStack} und
 * {@code GuiContainer} (siehe {@code AhFakeWarnerTransformer}); hier werden Einstellungen
 * geladen, gespeichert und an die Hooks übergeben sowie fällige Erinnerungen gemeldet.
 */
public class AhFakeWarnerAddon extends LabyModAddon {

  static final String PREFIX = "§c[AH-Fake-Warner] §f";
  private static final String YELLOW = "§e";

  private static final String KEY_ENABLED = "enabled";
  private static final String KEY_LANGUAGE = "language";
  private static final String KEY_WHITELIST = "whitelist";
  private static final String KEY_PATTERN = "signaturePattern";
  private static final String KEY_THRESHOLD = "threshold";
  private static final String KEY_ICED_OUT = "icedOutCheck";
  private static final String KEY_SPAWN_EGG = "spawnEggCheck";
  private static final String KEY_VERIFIED_NOTE = "verifiedNote";
  private static final String KEY_ADMIN_TEXT = "adminTextCheck";
  private static final String KEY_SLOT_FRAME = "slotFrame";
  private static final String KEY_CHAT_WARNING = "chatWarning";
  private static final String KEY_WARNING_SOUND = "warningSound";
  private static final String KEY_REMINDER_ENABLED = "reminderEnabled";
  private static final String KEY_REMINDER_KEY = "reminderKey";
  private static final String KEY_REMINDER_LEAD = "reminderLeadMinutes";
  private static final String KEY_REMINDER_HINT = "reminderHint";
  private static final String KEY_REMINDER_SOUND = "reminderSound";
  private static final String KEY_REMINDER_VOLUME = "reminderVolume";
  private static final String KEY_HIGHLIGHT_REMINDER = "highlightReminder";
  private static final String KEY_HIGHLIGHT_BID = "highlightBid";

  // Sound-Namen von 1.8.9 (ab 1.9 heißen sie anders)
  // Dorfbewohner-"Nein": klingt nach Ablehnung und ist im Spiel gut wiederzuerkennen
  private static final String WARNING_SOUND = "mob.villager.no";
  private static final long DUE_CHECK_MILLIS = 1000;

  private final AddonSettings settings = new AddonSettings();
  private final ReminderService reminders = new ReminderService();
  // Bleibt über Einstellungsänderungen erhalten, damit nicht erneut gewarnt wird
  private final FirstSeen firstSeen = new FirstSeen();
  private final Runnable warningSoundPlayer = new Runnable() {
    @Override
    public void run() {
      playSound(WARNING_SOUND);
    }
  };

  /** Merkt sich, ob der Eingriffs-Status in dieser Sitzung schon geprüft wurde. */
  private boolean statusChecked;
  private long lastDueCheck;
  private boolean soundErrorLogged;

  @Override
  public void onEnable() {
    System.out.println("[AH-Fake-Warner] Addon geladen, Tooltip-Eingriff "
        + (TooltipHook.isInstalled() ? "aktiv" : "fehlt") + ", Slot-Eingriff "
        + (SlotHook.isInstalled() ? "aktiv" : "fehlt") + ", Tasten-Eingriff "
        + (KeyHook.isInstalled() ? "aktiv" : "fehlt"));

    TooltipHook.setReminders(this.reminders);
    SlotHook.setReminders(this.reminders);
    ChatOutput chat = new ChatOutput() {
      @Override
      public void send(String text) {
        getApi().displayMessageInChat(PREFIX + text);
      }
    };
    KeyHook.setup(this.reminders, chat);
    TooltipHook.setChat(chat);

    // Es gibt kein Tick- oder Welt-betreten-Event; das Overlay wird aber in jedem Frame im
    // Spiel gezeichnet (auch unter offenen Inventaren)
    getApi().getEventManager().register(new RenderIngameOverlayEvent() {
      @Override
      public void onRender(float partialTicks) {
        if (!getApi().isIngame()) {
          return;
        }
        checkStatusOnce();
        checkDueReminders();
      }
    });

    // Clientseitiger Befehl /aht list|clear; true = nicht an den Server senden
    getApi().getEventManager().register(new MessageSendEvent() {
      @Override
      public boolean onSend(String message) {
        if (message.trim().equalsIgnoreCase("/aht sammeln")) {
          boolean on = CollectionStore.toggle();
          getApi().displayMessageInChat(PREFIX + Texts.get(on ? "collect.on" : "collect.off",
              CollectionStore.file()));
          return true;
        }
        List<String> answer = reminders.onCommand(message, settings.enabled);
        if (answer == null) {
          return false;
        }
        for (String line : answer) {
          getApi().displayMessageInChat(PREFIX + line);
        }
        return true;
      }
    });
  }

  // Beim ersten Mal im Spiel nur melden, falls ein Eingriff fehlt
  private void checkStatusOnce() {
    if (this.statusChecked) {
      return;
    }
    this.statusChecked = true;
    if (!TooltipHook.isInstalled() || !SlotHook.isInstalled() || !KeyHook.isInstalled()) {
      getApi().displayMessageInChat(PREFIX + "§c" + Texts.get("notInstalled",
          yesNo(TooltipHook.isInstalled()), yesNo(SlotHook.isInstalled()),
          yesNo(KeyHook.isInstalled())));
    }
  }

  private void checkDueReminders() {
    long now = System.currentTimeMillis();
    if (now - this.lastDueCheck < DUE_CHECK_MILLIS) {
      return;
    }
    this.lastDueCheck = now;
    // Für "Wie Spielsprache"; die Spielsprache kann sich jederzeit ändern
    Texts.setGameLocale(LanguageManager.lastLocaleCode);
    // Für "Höchstbietender: <Name>" in der Slot-Farbe; kann sich mit dem Account ändern
    SlotHook.setPlayerName(getApi().getPlayerUsername());
    for (String text : this.reminders.pollDue(now)) {
      getApi().displayMessageInChat(PREFIX + YELLOW + text);
      LabyMod.getInstance().notifyMessageRaw(Texts.get("reminder.title"), text);
      this.playReminderSound();
    }
  }

  private void playReminderSound() {
    String sound = this.settings.reminderSound.sound;
    if (sound == null) {
      return;
    }
    // Fallback ohne Lautstärke (fest 0,25), falls der Eingriff in PositionedSoundRecord fehlt
    if (!SoundHook.play(sound, this.settings.reminderVolume / 100F)) {
      this.playSound(sound);
    }
  }

  // LabyMods playSound erwartet eine ResourceLocation, deren Klassenname im Spiel verschleiert
  // ist; deshalb per Reflexion über die Parametertypen statt über den Namen
  private void playSound(String name) {
    try {
      Object minecraft = LabyModCore.getMinecraft();
      for (Method method : minecraft.getClass().getMethods()) {
        Class<?>[] parameters = method.getParameterTypes();
        if (method.getName().equals("playSound") && parameters.length == 2
            && parameters[1] == float.class) {
          Object sound = parameters[0].getConstructor(String.class).newInstance(name);
          method.invoke(minecraft, sound, 1F);
          return;
        }
      }
      throw new NoSuchMethodException("playSound");
    } catch (Throwable throwable) {
      if (!this.soundErrorLogged) {
        this.soundErrorLogged = true;
        System.err.println("[AH-Fake-Warner] Ton " + name + " konnte nicht abgespielt werden");
        throwable.printStackTrace();
      }
    }
  }

  @Override
  public void loadConfig() {
    JsonObject config = getConfig();
    this.settings.enabled = readBoolean(config, KEY_ENABLED, true);
    this.settings.language = readLanguage(config);
    this.settings.whitelist = readString(config, KEY_WHITELIST, AddonSettings.DEFAULT_WHITELIST);
    this.settings.signaturePattern = readString(config, KEY_PATTERN,
        SignatureExtractor.DEFAULT_PATTERN);
    this.settings.threshold = AddonSettings.clampThreshold(
        readInt(config, KEY_THRESHOLD, AddonSettings.DEFAULT_THRESHOLD));
    this.settings.icedOutCheck = readBoolean(config, KEY_ICED_OUT, true);
    this.settings.spawnEggCheck = readBoolean(config, KEY_SPAWN_EGG, true);
    this.settings.verifiedNote = readBoolean(config, KEY_VERIFIED_NOTE, true);
    this.settings.adminTextCheck = readBoolean(config, KEY_ADMIN_TEXT, true);
    this.settings.slotFrame = readBoolean(config, KEY_SLOT_FRAME, true);
    this.settings.chatWarning = readBoolean(config, KEY_CHAT_WARNING, false);
    this.settings.warningSound = readBoolean(config, KEY_WARNING_SOUND, true);
    this.settings.reminderEnabled = readBoolean(config, KEY_REMINDER_ENABLED, true);
    this.settings.reminderKey = readInt(config, KEY_REMINDER_KEY,
        AddonSettings.DEFAULT_REMINDER_KEY);
    this.settings.reminderLeadMinutes = AddonSettings.clampLeadMinutes(
        readInt(config, KEY_REMINDER_LEAD, 2));
    this.settings.reminderHint = readBoolean(config, KEY_REMINDER_HINT, true);
    this.settings.reminderSound = readReminderSound(config);
    this.settings.reminderVolume = AddonSettings.clampVolume(
        readInt(config, KEY_REMINDER_VOLUME, 100));
    this.settings.highlightReminder = readBoolean(config, KEY_HIGHLIGHT_REMINDER, true);
    this.settings.highlightBid = readBoolean(config, KEY_HIGHLIGHT_BID, true);
    this.applySettings();
  }

  @Override
  protected void fillSettings(List<SettingsElement> list) {
    list.add(new HeaderElement("AH-Fake-Warner"));

    list.add(new BooleanElement("Aktiviert", new IconData(Material.LEVER),
        new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.enabled = value;
            save(KEY_ENABLED, value);
          }
        }, this.settings.enabled));

    // Wie im LabyMod-4-Addon: betrifft Meldungen und Hinweise, nicht diese Einstellungsseite
    DropDownMenu<Texts.Language> languageMenu =
        new DropDownMenu<Texts.Language>("", 0, 0, 0, 0)
            .fill(Texts.Language.values());
    languageMenu.setSelected(this.settings.language);
    DropDownElement<Texts.Language> language = new DropDownElement<Texts.Language>(
        "Sprache der Meldungen", languageMenu, new IconData(Material.BOOK_AND_QUILL),
        new DropDownElement.DrowpDownLoadValue<Texts.Language>() {
          @Override
          public Texts.Language load(String value) {
            return Texts.Language.valueOf(value);
          }
        });
    language.setChangeListener(new Consumer<Texts.Language>() {
      @Override
      public void accept(Texts.Language value) {
        settings.language = value;
        save(KEY_LANGUAGE, value.name());
      }
    });
    language.bindDescription("Sprache der Chat-Meldungen und Hinweise des Addons, unabhängig"
        + " von der Spielsprache. Die Einstellungsseite selbst bleibt deutsch.");
    list.add(language);

    StringElement whitelist = new StringElement("Vertrauenswürdige Signierer",
        new IconData(Material.NAME_TAG), this.settings.whitelist, new Consumer<String>() {
          @Override
          public void accept(String value) {
            settings.whitelist = value;
            save(KEY_WHITELIST, value);
          }
        });
    whitelist.maxLength(256);
    whitelist.bindDescription("Namen echter Signierer, durch Komma getrennt. Standard ist "
        + AddonSettings.DEFAULT_WHITELIST + " (offizielle Admin-Items). Solange die Liste leer"
        + " ist, wird keine Signatur geprüft.");
    list.add(whitelist);

    StringElement pattern = new StringElement("Muster der Signatur-Zeile",
        new IconData(Material.PAPER), this.settings.signaturePattern, new Consumer<String>() {
          @Override
          public void accept(String value) {
            settings.signaturePattern = value;
            save(KEY_PATTERN, value);
          }
        });
    pattern.maxLength(256);
    pattern.bindDescription("Regulärer Ausdruck für die Signatur-Zeile. Der erste Treffer in"
        + " Klammern ist der Name des Signierers. Nur ändern, wenn das Auktionshaus sein Format"
        + " ändert. Ungültige Eingaben nutzen den Standard.");
    list.add(pattern);

    SliderElement threshold = new SliderElement("Ähnlichkeits-Schwelle",
        new IconData(Material.REDSTONE_COMPARATOR), this.settings.threshold);
    threshold.setRange(0, AddonSettings.MAX_THRESHOLD);
    threshold.setSteps(1);
    threshold.addCallback(new Consumer<Integer>() {
      @Override
      public void accept(Integer value) {
        settings.threshold = AddonSettings.clampThreshold(value);
        save(KEY_THRESHOLD, settings.threshold);
      }
    });
    threshold.bindDescription("Wie viele Buchstaben ein Name abweichen darf, um als"
        + " \"Mögliche Fälschung\" zu gelten (0 = nur verwechselbare Zeichen wie I/l oder 0/O).");
    list.add(threshold);

    BooleanElement icedOut = new BooleanElement("Iced-Out-Fälschungen prüfen",
        new IconData(Material.DIAMOND), new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.icedOutCheck = value;
            save(KEY_ICED_OUT, value);
          }
        }, this.settings.icedOutCheck);
    icedOut.bindDescription("Warnt bei \"Iced Out\"-Items ohne Verzauberung, denn echte tragen"
        + " immer eine.");
    list.add(icedOut);

    BooleanElement adminText = new BooleanElement("Admin-Texte ohne Signatur prüfen",
        new IconData(Material.GOLD_INGOT), new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.adminTextCheck = value;
            save(KEY_ADMIN_TEXT, value);
          }
        }, this.settings.adminTextCheck);
    adminText.bindDescription("Warnt, wenn ein Item wie ein Admin-Item formuliert ist (z. B."
        + " \"Vergibt ein Farbrecht!\"), aber nicht die echte Signatur trägt.");
    list.add(adminText);

    BooleanElement spawnEgg = new BooleanElement("Falsch benannte Spawn-Eier prüfen",
        new IconData(Material.MONSTER_EGG), new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.spawnEggCheck = value;
            save(KEY_SPAWN_EGG, value);
          }
        }, this.settings.spawnEggCheck);
    spawnEgg.bindDescription("Warnt, wenn der Name eines Spawn-Eis ein anderes Mob nennt als das"
        + " Ei wirklich enthält.");
    list.add(spawnEgg);

    BooleanElement verified = new BooleanElement("Hinweis bei echten Items",
        new IconData(Material.EMERALD), new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.verifiedNote = value;
            save(KEY_VERIFIED_NOTE, value);
          }
        }, this.settings.verifiedNote);
    verified.bindDescription("Zeigt im Tooltip eine grüne Zeile, warum das Addon ein Item für"
        + " echt hält.");
    list.add(verified);

    list.add(new BooleanElement("Roter Rahmen um Slots", new IconData(Material.ITEM_FRAME),
        new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.slotFrame = value;
            save(KEY_SLOT_FRAME, value);
          }
        }, this.settings.slotFrame));

    BooleanElement chatWarning = new BooleanElement("Einmalige Chat-Warnung",
        new IconData(Material.PAPER), new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.chatWarning = value;
            save(KEY_CHAT_WARNING, value);
          }
        }, this.settings.chatWarning);
    chatWarning.bindDescription("Schreibt beim ersten Hovern über ein gefälschtes Item eine"
        + " Warnung in den Chat (nur für dich sichtbar).");
    list.add(chatWarning);

    BooleanElement warningSound = new BooleanElement("Warnton beim ersten Hovern",
        new IconData(Material.REDSTONE_TORCH_ON), new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.warningSound = value;
            save(KEY_WARNING_SOUND, value);
          }
        }, this.settings.warningSound);
    warningSound.bindDescription("Spielt einmal pro gefälschtem Item einen Ton, wenn du zum"
        + " ersten Mal darüber hoverst.");
    list.add(warningSound);

    this.fillReminderSettings(list);
    this.fillHighlightSettings(list);
  }

  private void fillHighlightSettings(List<SettingsElement> list) {
    list.add(new HeaderElement("Slot-Farben"));

    BooleanElement reminder = new BooleanElement("Slots mit Timer einfärben",
        new IconData(Material.WATCH), new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.highlightReminder = value;
            save(KEY_HIGHLIGHT_REMINDER, value);
          }
        }, this.settings.highlightReminder);
    reminder.bindDescription("Blau: Auktionen, für die du mit der Taste eine Erinnerung gesetzt"
        + " hast.");
    list.add(reminder);

    BooleanElement bid = new BooleanElement("Slots mit eigenem Gebot einfärben",
        new IconData(Material.EMPTY_MAP), new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.highlightBid = value;
            save(KEY_HIGHLIGHT_BID, value);
          }
        }, this.settings.highlightBid);
    bid.bindDescription("Grün: wird erkannt, wenn du aktuell Höchstbietender bist oder ein"
        + " Gebotslimit gesetzt hast. Beides zusammen: diagonal gestreift.");
    list.add(bid);
  }

  private void fillReminderSettings(List<SettingsElement> list) {
    list.add(new HeaderElement("Auktions-Erinnerung"));

    list.add(new BooleanElement("Erinnerungen aktiv", new IconData(Material.WATCH),
        new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.reminderEnabled = value;
            save(KEY_REMINDER_ENABLED, value);
          }
        }, this.settings.reminderEnabled));

    KeyElement key = new KeyElement("Taste (beim Hovern)", new IconData(Material.PAPER),
        this.settings.reminderKey, new Consumer<Integer>() {
          @Override
          public void accept(Integer value) {
            settings.reminderKey = value;
            save(KEY_REMINDER_KEY, value);
          }
        });
    key.bindDescription("Über einer Auktion drücken, um eine Erinnerung zu setzen oder zu"
        + " entfernen. Liste mit /aht, löschen mit /aht clear.");
    list.add(key);

    SliderElement lead = new SliderElement("Minuten vor Ablauf erinnern",
        new IconData(Material.COMPASS), this.settings.reminderLeadMinutes);
    lead.setRange(0, AddonSettings.MAX_LEAD_MINUTES);
    lead.setSteps(1);
    lead.addCallback(new Consumer<Integer>() {
      @Override
      public void accept(Integer value) {
        settings.reminderLeadMinutes = AddonSettings.clampLeadMinutes(value);
        save(KEY_REMINDER_LEAD, settings.reminderLeadMinutes);
      }
    });
    list.add(lead);

    BooleanElement hint = new BooleanElement("Timer im Tooltip vorschlagen",
        new IconData(Material.BOOK_AND_QUILL), new Consumer<Boolean>() {
          @Override
          public void accept(Boolean value) {
            settings.reminderHint = value;
            save(KEY_REMINDER_HINT, value);
          }
        }, this.settings.reminderHint);
    hint.bindDescription("Zeigt bei Auktionen an, mit welcher Taste du eine Erinnerung setzt.");
    list.add(hint);

    DropDownMenu<AddonSettings.ReminderSound> soundMenu =
        new DropDownMenu<AddonSettings.ReminderSound>("", 0, 0, 0, 0)
            .fill(AddonSettings.ReminderSound.values());
    soundMenu.setSelected(this.settings.reminderSound);
    DropDownElement<AddonSettings.ReminderSound> sound =
        new DropDownElement<AddonSettings.ReminderSound>("Ton der Erinnerung", soundMenu,
            new IconData(Material.NOTE_BLOCK),
            new DropDownElement.DrowpDownLoadValue<AddonSettings.ReminderSound>() {
              @Override
              public AddonSettings.ReminderSound load(String value) {
                return AddonSettings.ReminderSound.valueOf(value);
              }
            });
    sound.setChangeListener(new Consumer<AddonSettings.ReminderSound>() {
      @Override
      public void accept(AddonSettings.ReminderSound value) {
        settings.reminderSound = value;
        save(KEY_REMINDER_SOUND, value.name());
      }
    });
    sound.bindDescription("Ton, der bei einer fälligen Auktions-Erinnerung abgespielt wird.");
    list.add(sound);

    SliderElement volume = new SliderElement("Lautstärke der Erinnerung",
        new IconData(Material.JUKEBOX), this.settings.reminderVolume);
    volume.setRange(0, 100);
    volume.setSteps(1);
    volume.addCallback(new Consumer<Integer>() {
      @Override
      public void accept(Integer value) {
        settings.reminderVolume = AddonSettings.clampVolume(value);
        save(KEY_REMINDER_VOLUME, settings.reminderVolume);
      }
    });
    volume.bindDescription("0 bis 100 Prozent");
    list.add(volume);
  }

  // Wert in die Addon-Konfiguration schreiben, speichern und sofort übernehmen
  private void save(String key, Object value) {
    JsonObject config = getConfig();
    if (value instanceof Boolean) {
      config.addProperty(key, (Boolean) value);
    } else if (value instanceof Number) {
      config.addProperty(key, (Number) value);
    } else {
      config.addProperty(key, String.valueOf(value));
    }
    saveConfig();
    this.applySettings();
  }

  private void applySettings() {
    Texts.setLanguage(this.settings.language);
    TooltipHook.setWarner(this.settings.createWarner());
    TooltipHook.configureFirstHover(this.firstSeen,
        this.settings.enabled && this.settings.chatWarning,
        this.settings.enabled && this.settings.warningSound ? this.warningSoundPlayer : null);
    SlotHook.configure(this.settings.enabled && this.settings.slotFrame,
        this.settings.enabled && this.settings.highlightReminder,
        this.settings.enabled && this.settings.highlightBid);

    int key = this.settings.reminderKey;
    boolean hasKey = key > Keyboard.KEY_NONE;
    this.reminders.configure(this.settings.enabled && this.settings.reminderEnabled,
        hasKey ? key : ReminderService.NO_KEY, hasKey ? keyName(key) : "",
        this.settings.reminderLeadMinutes, this.settings.reminderHint);
  }

  private static String keyName(int key) {
    String name = Keyboard.getKeyName(key);
    return name != null ? name : String.valueOf(key);
  }

  private static String yesNo(boolean value) {
    return Texts.get(value ? "yes" : "no");
  }

  private static AddonSettings.ReminderSound readReminderSound(JsonObject config) {
    String name = readString(config, KEY_REMINDER_SOUND, AddonSettings.ReminderSound.PLING.name());
    try {
      return AddonSettings.ReminderSound.valueOf(name);
    } catch (IllegalArgumentException unknown) {
      return AddonSettings.ReminderSound.PLING;
    }
  }

  private static Texts.Language readLanguage(JsonObject config) {
    String name = readString(config, KEY_LANGUAGE, Texts.Language.GERMAN.name());
    try {
      return Texts.Language.valueOf(name);
    } catch (IllegalArgumentException unknown) {
      return Texts.Language.GERMAN;
    }
  }

  private static boolean readBoolean(JsonObject config, String key, boolean fallback) {
    JsonElement element = config.get(key);
    try {
      return element != null && element.isJsonPrimitive() ? element.getAsBoolean() : fallback;
    } catch (RuntimeException invalid) {
      return fallback;
    }
  }

  private static String readString(JsonObject config, String key, String fallback) {
    JsonElement element = config.get(key);
    return element != null && element.isJsonPrimitive() ? element.getAsString() : fallback;
  }

  private static int readInt(JsonObject config, String key, int fallback) {
    JsonElement element = config.get(key);
    try {
      return element != null && element.isJsonPrimitive() ? element.getAsInt() : fallback;
    } catch (RuntimeException invalid) {
      return fallback;
    }
  }
}
