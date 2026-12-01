package org.Cry_Legende.sHDeathHologram;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import de.oliver.fancyholograms.api.FancyHologramsPlugin;
import de.oliver.fancyholograms.api.HologramManager;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class SHDeathHologram extends JavaPlugin {

    private HologramManager hologramManager; // Stockage de la référence
    private boolean placeholderAPIEnabled;
    private DeathListener deathListener;
    private Messages messages;
    // config.yml du serveur complété par le jar, remplacé par /shdeathhologram reload ; lu à chaque mort
    private volatile YamlConfiguration config;

    @Override
    public void onEnable() {
        config = loadConfigAtStartup(); // Crée config.yml à partir des ressources s'il n'existe pas
        messages = new Messages(this);
        messages.loadAtStartup();

        if (!setupDependencies()) {
            getLogger().severe("Échec de la configuration des dépendances. Désactivation de SHDeathHologram.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Enregistrer le listener seulement si les dépendances sont OK
        // Le DeathListener lui-même vérifiera si hologramManager est non-null avant d'agir
        deathListener = new DeathListener(this);
        getServer().getPluginManager().registerEvents(deathListener, this);
        PluginCommand command = getCommand("shdeathhologram");
        if (command != null) {
            AdminCommand admin = new AdminCommand(this);
            command.setExecutor(admin);
            command.setTabCompleter(admin);
        }
    }

    @Override
    public void onDisable() {
        // Les hologrammes de mort encore affichés partent avec le plugin
        if (deathListener != null) {
            deathListener.shutdown();
        }
    }

    Messages messages() {
        return messages;
    }

    /** config.yml tel que lu par le dernier chargement réussi, avec les valeurs du jar par défaut. */
    @Override
    public FileConfiguration getConfig() {
        return config != null ? config : super.getConfig();
    }

    /**
     * config.yml du dossier du plugin, complété par les options nouvelles du jar. Illisible au démarrage : les valeurs
     * du jar s'appliquent et l'erreur est écrite dans la console.
     */
    private YamlConfiguration loadConfigAtStartup() {
        try {
            return FichierConfig.charger(this, "config.yml");
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe("config.yml illisible, valeurs du jar utilisées : " + Messages.describe(Messages.cause(e)));
            YamlConfiguration fallback = new YamlConfiguration();
            try (InputStream in = getResource("config.yml")) {
                if (in != null) {
                    fallback.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
                }
            } catch (IOException jar) {
                getLogger().warning("config.yml du jar illisible : " + jar.getMessage());
            }
            return fallback;
        }
    }

    /**
     * Relit config.yml et messages.yml. Renvoie null si tout est lu, sinon « fichier : erreur » : l'ancienne
     * configuration reste alors en mémoire. Les réglages sont lus à chaque mort, il n'y a rien d'autre à relancer.
     */
    String reloadAll() {
        YamlConfiguration loadedConfig;
        try {
            loadedConfig = FichierConfig.charger(this, "config.yml");
        } catch (IOException | InvalidConfigurationException e) {
            return "config.yml : " + Messages.describe(Messages.cause(e));
        }
        YamlConfiguration loadedMessages;
        try {
            loadedMessages = messages.read();
        } catch (IOException | InvalidConfigurationException e) {
            return Messages.FILE + " : " + Messages.describe(Messages.cause(e));
        }
        config = loadedConfig;
        messages.apply(loadedMessages);
        return null;
    }

    private boolean setupDependencies() {
        // 1. Vérification et initialisation de FancyHolograms
        if (getServer().getPluginManager().getPlugin("FancyHolograms") == null) {
            getLogger().severe("FancyHolograms n'a pas été trouvé. Ce plugin est indispensable pour SHDeathHologram.");
            return false;
        }

        try {
            // Tenter de récupérer le HologramManager.
            // Si FancyHolograms est bien listé en 'depend' dans plugin.yml,
            // son onEnable() aura été appelé avant celui-ci, et .get() devrait être sûr.
            this.hologramManager = FancyHologramsPlugin.get().getHologramManager();
            if (this.hologramManager == null) {
                // Ce cas ne devrait pas arriver si FancyHologramsPlugin.get() réussit
                // et que le plugin est correctement codé, mais c'est une sécurité.
                getLogger().severe("FancyHolograms est détecté, mais son HologramManager n'a pas pu être initialisé.");
                return false;
            }
        } catch (NoClassDefFoundError e) {
            getLogger().severe("Erreur de définition de classe lors de la connexion à FancyHolograms. " +
                "Assurez-vous que le JAR de FancyHolograms est correctement installé et compatible. Erreur: " + e.getMessage());
            return false;
        } catch (IllegalStateException e) {
            getLogger().severe("État illégal lors de la tentative d'accès à FancyHolograms. " +
                "Cela peut indiquer que FancyHolograms n'est pas encore complètement activé. Erreur: " + e.getMessage());
            return false;
        } catch (Exception e) { // Capture d'autres exceptions inattendues
            getLogger().severe("Une erreur inattendue est survenue lors de la connexion à FancyHolograms: " + e.getMessage());
            e.printStackTrace(); // Afficher la stack trace pour un débogage plus poussé
            return false;
        }

        // 2. Vérification de PlaceholderAPI (dépendance optionnelle/soft)
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            this.placeholderAPIEnabled = true;
        } else {
            this.placeholderAPIEnabled = false;
            getLogger().info("PlaceholderAPI n'a pas été trouvé. Les placeholders de PAPI ne seront pas disponibles.");
        }

        return true;
    }

    /**
     * Vérifie si PlaceholderAPI est activé sur le serveur.
     *
     * @return true si PlaceholderAPI est activé, false sinon.
     */
    public boolean isPlaceholderAPIEnabled() {
        return placeholderAPIEnabled;
    }

    /**
     * Récupère le HologramManager de FancyHolograms.
     *
     * @return Le HologramManager, ou null si FancyHolograms n'est pas disponible ou n'a pas pu être initialisé.
     */
    public HologramManager getHologramManager() {
        return this.hologramManager; // Retourne la référence stockée
    }
}
