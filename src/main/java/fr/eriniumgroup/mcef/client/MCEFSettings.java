/*
 *     MCEF (Minecraft Chromium Embedded Framework)
 *     Copyright (C) 2023 CinemaMod Group
 *
 *     This library is free software; you can redistribute it and/or
 *     modify it under the terms of the GNU Lesser General Public
 *     License as published by the Free Software Foundation; either
 *     version 2.1 of the License, or (at your option) any later version.
 *
 *     This library is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 *     Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public
 *     License along with this library; if not, write to the Free Software
 *     Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301
 *     USA
 */

// Fichier de MCEF 2.1.6 (CinemaMod Group) modifié par Erinium en décembre 2026 : voir THIRD_PARTY.md.

package fr.eriniumgroup.mcef.client;

import net.minecraft.client.Minecraft;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;

public class MCEFSettings {
    // Erinium : calcule a l'usage (et non a l'initialisation de la classe) pour que les reglages se testent sans client.
    private static Path path() {
        return Minecraft.getInstance().gameDirectory
                .toPath()
                .resolve("config")
                .resolve("mcef")
                .resolve("mcef.properties");
    }
    private static final String OFFICIAL_MIRROR_HOST = "mcef-download.cinemamod.com";
    private static int deleteRetries = 0;

    private boolean skipDownload;
    private String downloadMirror;
    private String userAgent;
    private boolean useCache;
    // Erinium : cadence maximale des pages web des GUI (clé gui-frame-rate).
    private GuiFrameRate guiFrameRate;

    public MCEFSettings() {
        skipDownload = false;
        // Erinium : Releases GitHub de notre fork de java-cef (un tag par commit du fork, un asset par plateforme).
        downloadMirror = "https://github.com/JLSkyzer/erinium-java-cef/releases/download";
        userAgent = null;
        useCache = true;
        guiFrameRate = GuiFrameRate.DEFAULT;
    }

    public boolean isSkipDownload() {
        return skipDownload;
    }

    public void setSkipDownload(boolean skipDownload) {
        this.skipDownload = skipDownload;
        saveAsync();
    }

    public String getDownloadMirror() {
        return downloadMirror;
    }

    public void setDownloadMirror(String downloadMirror) {
        this.downloadMirror = downloadMirror;
        saveAsync();
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
        saveAsync();
    }

    public boolean isUsingCache() {
        return useCache;
    }

    public void setUseCache(boolean useCache) {
        this.useCache = useCache;
        saveAsync();
    }

    public GuiFrameRate getGuiFrameRate() {
        return guiFrameRate;
    }

    public void setGuiFrameRate(GuiFrameRate guiFrameRate) {
        this.guiFrameRate = guiFrameRate;
        saveAsync();
    }

    public void saveAsync() {
        CompletableFuture.runAsync(() -> {
            try {
                save();
            } catch (IOException e) {
                e.printStackTrace();
            }
        });
    }

    public void save() throws IOException {
        File file = path().toFile();

        file.getParentFile().mkdirs();

        if (!file.exists()) {
            file.createNewFile();
        }

        Properties properties = new Properties();
        properties.setProperty("skip-download", String.valueOf(skipDownload));
        properties.setProperty("download-mirror", String.valueOf(downloadMirror));
        properties.setProperty("user-agent", String.valueOf(userAgent));
        properties.setProperty("use-cache", String.valueOf(useCache));
        properties.setProperty("gui-frame-rate", String.valueOf(guiFrameRate.fps()));

        try (FileOutputStream output = new FileOutputStream(file)) {
            properties.store(output, null);
        }
    }

    /**
     * Applique les cles presentes ; une cle absente (fichier vide, tronque par un arret pendant la sauvegarde, ou ecrit
     * par une version plus ancienne) laisse la valeur par defaut. Avant, un miroir absent devenait {@code null} et
     * faisait echouer le telechargement des natifs par une NullPointerException.
     */
    void applyProperties(Properties properties) {
        String valeur = properties.getProperty("skip-download");
        if (valeur != null) skipDownload = Boolean.parseBoolean(valeur);
        valeur = properties.getProperty("download-mirror");
        // Erinium : l'adresse de MCEF officiel, restee dans le fichier d'un pack qui l'utilisait, n'a pas nos natifs.
        if (valeur != null && !valeur.isBlank() && !valeur.equals("null") && !valeur.contains(OFFICIAL_MIRROR_HOST)) downloadMirror = valeur;
        valeur = properties.getProperty("user-agent");
        if (valeur != null && !valeur.equals("null")) userAgent = valeur;
        valeur = properties.getProperty("use-cache");
        if (valeur != null) useCache = Boolean.parseBoolean(valeur);
        // Clé absente ou illisible : cadence par défaut, sans exception (elle sera écrite à la prochaine sauvegarde).
        guiFrameRate = GuiFrameRate.parse(properties.getProperty("gui-frame-rate"));
    }

    public void load() throws IOException {
        File file = path().toFile();

        if (!file.exists()) {
            save();
        }

        Properties properties = new Properties();

        try (FileInputStream input = new FileInputStream(file)) {
            properties.load(input);
        }

        try {
            applyProperties(properties);
        } catch (Exception e) {
            // Delete and re-create the file if there was a parsing error
            if (deleteRetries++ > 20)
                return; // Stop gap
            file.delete();
            save();
        }
    }
}
