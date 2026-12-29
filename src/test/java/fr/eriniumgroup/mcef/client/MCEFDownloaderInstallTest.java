package fr.eriniumgroup.mcef.client;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Properties;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Installation des natifs : ce qui distingue une installation complete d'une installation cassee ou interrompue. */
class MCEFDownloaderInstallTest {

    @TempDir
    Path dir;

    private static byte[] targz(String nom, String contenu) throws IOException {
        var bytes = new java.io.ByteArrayOutputStream();
        try (TarArchiveOutputStream tar = new TarArchiveOutputStream(new GzipCompressorOutputStream(bytes))) {
            byte[] data = contenu.getBytes(StandardCharsets.UTF_8);
            TarArchiveEntry e = new TarArchiveEntry(nom);
            e.setSize(data.length);
            tar.putArchiveEntry(e);
            tar.write(data);
            tar.closeArchiveEntry();
        }
        return bytes.toByteArray();
    }

    private static String sha256(byte[] b) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    @Test
    void offlineCacheMustMatchTheEmbeddedCommit() throws IOException {
        Files.writeString(dir.resolve("windows_amd64.tar.gz.sha256"),"abc");
        Path root=Files.createDirectories(dir.resolve("windows_amd64"));
        for(String name : java.util.List.of("jcef.dll","libcef.dll","jcef_helper.exe","icudtl.dat","resources.pak"))Files.writeString(root.resolve(name),"x");
        assertFalse(MCEFDownloader.nativesInstalledForCommit(dir.toFile(),"windows_amd64","new"));
        Files.writeString(root.resolve(".mcef-cef-commit"),"old");
        assertFalse(MCEFDownloader.nativesInstalledForCommit(dir.toFile(),"windows_amd64","new"));
        Files.writeString(root.resolve(".mcef-cef-commit"),"new");
        assertTrue(MCEFDownloader.nativesInstalledForCommit(dir.toFile(),"windows_amd64","new"));
    }

    @Test
    void uneInstallationSansSonDossierDePlateformeNEstPasInstallee() throws IOException {
        Files.writeString(dir.resolve("windows_amd64.tar.gz.sha256"), "abc");
        assertFalse(MCEFDownloader.nativesInstalled(dir.toFile(), "windows_amd64"));
    }

    @Test
    void unDossierDePlateformeVideNEstPasUneInstallation() throws IOException {
        Files.writeString(dir.resolve("windows_amd64.tar.gz.sha256"), "abc");
        Files.createDirectories(dir.resolve("windows_amd64"));
        assertFalse(MCEFDownloader.nativesInstalled(dir.toFile(), "windows_amd64"));
    }

    @Test
    void uneInstallationSansSomme_NEstPasInstallee() throws IOException {
        Files.createDirectories(dir.resolve("windows_amd64"));
        Files.writeString(dir.resolve("windows_amd64/jcef.dll"), "x");
        assertFalse(MCEFDownloader.nativesInstalled(dir.toFile(), "windows_amd64"));
    }

    @Test
    void sommeEtBibliothequesCompletesFontUneInstallation() throws IOException {
        Files.writeString(dir.resolve("windows_amd64.tar.gz.sha256"), "abc");
        Path root=Files.createDirectories(dir.resolve("windows_amd64"));
        Files.writeString(root.resolve("jcef.dll"), "x");
        assertFalse(MCEFDownloader.nativesInstalled(dir.toFile(), "windows_amd64"));
        for(String name : java.util.List.of("libcef.dll","jcef_helper.exe","icudtl.dat","resources.pak"))
            Files.writeString(root.resolve(name),"x");
        assertTrue(MCEFDownloader.nativesInstalled(dir.toFile(), "windows_amd64"));
        Files.writeString(root.resolve("libcef.dll"),"");
        assertFalse(MCEFDownloader.nativesInstalled(dir.toFile(), "windows_amd64"));
    }

    @Test
    void uneArchiveDontLaSommeCorrespondEstAcceptee() throws Exception {
        byte[] data = targz("a.txt", "bonjour");
        Path archive = Files.write(dir.resolve("p.tar.gz"), data);
        Path somme = Files.writeString(dir.resolve("p.tar.gz.sha256"), sha256(data).toUpperCase() + "  p.tar.gz\n");
        assertDoesNotThrow(() -> MCEFDownloader.verifyArchive(archive.toFile(), somme.toFile()));
    }

    @Test
    void uneArchiveDontLaSommeDiffereEstRefusee() throws Exception {
        Path archive = Files.write(dir.resolve("p.tar.gz"), targz("a.txt", "bonjour"));
        Path somme = Files.writeString(dir.resolve("p.tar.gz.sha256"), sha256(new byte[] {1, 2, 3}));
        assertThrows(IOException.class, () -> MCEFDownloader.verifyArchive(archive.toFile(), somme.toFile()));
    }

    @Test
    void uneArchiveCorrompueFaitEchouerLExtraction() throws Exception {
        byte[] data = targz("a.txt", "x".repeat(5000));
        byte[] coupee = java.util.Arrays.copyOf(data, data.length / 2);
        File archive = Files.write(dir.resolve("p.tar.gz"), coupee).toFile();
        assertThrows(IOException.class, () -> MCEFDownloader.extractTarGz(archive, dir.resolve("out").toFile()));
    }

    @Test
    void uneArchiveCompleteS_extraitDansLeDossier() throws Exception {
        File archive = Files.write(dir.resolve("p.tar.gz"), targz("windows_amd64/jcef.dll", "dll")).toFile();
        MCEFDownloader.extractTarGz(archive, dir.resolve("out").toFile());
        assertEquals("dll", Files.readString(dir.resolve("out/windows_amd64/jcef.dll")));
    }

    @Test
    void desReglagesSansAucuneCleGardentLesValeursParDefaut() {
        MCEFSettings s = new MCEFSettings();
        String miroir = s.getDownloadMirror();
        s.applyProperties(new Properties());
        assertEquals(miroir, s.getDownloadMirror());
        assertEquals(GuiFrameRate.DEFAULT, s.getGuiFrameRate());
        assertTrue(s.isUsingCache());
        assertFalse(s.isSkipDownload());
    }

    @Test
    void desReglagesPartielsNeFontPerdreQueLesCleManquantes() {
        Properties p = new Properties();
        p.setProperty("skip-download", "true");
        p.setProperty("gui-frame-rate", "30");
        MCEFSettings s = new MCEFSettings();
        String miroir = s.getDownloadMirror();
        s.applyProperties(p);
        assertTrue(s.isSkipDownload());
        assertEquals(GuiFrameRate.FPS_30, s.getGuiFrameRate());
        assertEquals(miroir, s.getDownloadMirror());
    }

    /** Un pack passe de MCEF officiel a ce fork garde son fichier de reglages : son ancien miroir n'a pas nos natifs. */
    @Test
    void leMiroirDeMcefOfficielEstIgnore() {
        MCEFSettings s = new MCEFSettings();
        String miroir = s.getDownloadMirror();
        Properties p = new Properties();
        p.setProperty("download-mirror", "https://mcef-download.cinemamod.com");
        s.applyProperties(p);
        assertEquals(miroir, s.getDownloadMirror());
        p.setProperty("download-mirror", "https://miroir.exemple/natifs");
        s.applyProperties(p);
        assertEquals("https://miroir.exemple/natifs", s.getDownloadMirror());
    }
}
