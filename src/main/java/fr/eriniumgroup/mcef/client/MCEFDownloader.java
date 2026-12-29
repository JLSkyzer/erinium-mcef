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

import fr.eriniumgroup.mcef.client.internal.MCEFDownloadListener;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.apache.commons.io.FileUtils;

import java.io.*;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.net.URL;

/**
 * Télécharge, vérifie et installe les natifs de java-cef. Ils viennent des Releases de notre fork de java-cef, sauf
 * miroir différent dans {@link MCEFSettings}.
 */
public class MCEFDownloader {
    private static final String JAVA_CEF_DOWNLOAD_URL = "${host}/natifs-${java-cef-commit}/${platform}.tar.gz";
    private static final String JAVA_CEF_CHECKSUM_DOWNLOAD_URL = "${host}/natifs-${java-cef-commit}/${platform}.tar.gz.sha256";

    private final String host;
    private final String javaCefCommitHash;
    private final MCEFPlatform platform;

    public MCEFDownloader(String host, String javaCefCommitHash, MCEFPlatform platform) {
        if (host == null) throw new IllegalArgumentException("miroir de telechargement inconnu");
        if (javaCefCommitHash == null) throw new IllegalArgumentException("commit java-cef inconnu");
        this.host = host;
        this.javaCefCommitHash = javaCefCommitHash;
        this.platform = platform;
    }

    public String getHost() {
        return host;
    }

    public String getJavaCefDownloadUrl() {
        return formatURL(JAVA_CEF_DOWNLOAD_URL);
    }

    public String getJavaCefChecksumDownloadUrl() {
        return formatURL(JAVA_CEF_CHECKSUM_DOWNLOAD_URL);
    }

    private String formatURL(String url) {
        return url
                .replace("${host}", host)
                .replace("${java-cef-commit}", javaCefCommitHash)
                .replace("${platform}", platform.getNormalizedName());
    }

    public void downloadJavaCefBuild() throws IOException {
        File mcefLibrariesPath = new File(System.getProperty("mcef.libraries.path"));
        MCEFDownloadListener.INSTANCE.setTask("erinium_mcef.download.chromium");
        downloadFile(getJavaCefDownloadUrl(), new File(mcefLibrariesPath, platform.getNormalizedName() + ".tar.gz"));
    }

    /**
     * @return true if the jcef build checksum file matches the remote checksum file (for the {@link MCEFDownloader#javaCefCommitHash}),
     * false if the jcef build checksum file did not exist or did not match; this means we should redownload JCEF
     * @throws IOException
     */
    public boolean downloadJavaCefChecksum() throws IOException {
        File mcefLibrariesPath = new File(System.getProperty("mcef.libraries.path"));
        File jcefBuildHashFileTemp = new File(mcefLibrariesPath, platform.getNormalizedName() + ".tar.gz.sha256.temp");
        File jcefBuildHashFile = new File(mcefLibrariesPath, platform.getNormalizedName() + ".tar.gz.sha256");

        MCEFDownloadListener.INSTANCE.setTask("erinium_mcef.download.checksum");
        downloadFile(getJavaCefChecksumDownloadUrl(), jcefBuildHashFileTemp);

        if (jcefBuildHashFile.exists()) {
            boolean sameContent = FileUtils.contentEquals(jcefBuildHashFile, jcefBuildHashFileTemp);
            if (sameContent) {
                jcefBuildHashFileTemp.delete();
                return true;
            } else {
                MCEF.getLogger().warn("JCEF Hash does not match.");
            }
        } else {
            MCEF.getLogger().warn("Failed to download JCEF hash.");
        }

        // Erinium : la somme distante reste en « .temp » tant que l'installation n'est pas complete. L'original la
        // posait ici, avant le telechargement : un arret pendant les ~120 Mo, ou une extraction echouee, laissait une
        // somme « a jour » sur des natifs absents, et rien n'etait plus jamais retelecharge.
        return false;
    }

    /**
     * Verifie l'archive telechargee, l'extrait, puis seulement alors enregistre la somme de controle : l'installation
     * est complete ou elle n'est pas marquee comme telle. Echec : l'archive est supprimee et l'erreur remonte.
     */
    public void extractJavaCefBuild(boolean delete) throws IOException {
        File mcefLibrariesPath = new File(System.getProperty("mcef.libraries.path"));
        File tarGzArchive = new File(mcefLibrariesPath, platform.getNormalizedName() + ".tar.gz");
        File jcefBuildHashFileTemp = new File(mcefLibrariesPath, platform.getNormalizedName() + ".tar.gz.sha256.temp");
        File jcefBuildHashFile = new File(mcefLibrariesPath, platform.getNormalizedName() + ".tar.gz.sha256");
        try {
            NativeInstallTransaction.install(mcefLibrariesPath.toPath(),platform.getNormalizedName(),jcefBuildHashFile.toPath(),jcefBuildHashFileTemp.toPath(),(staging,pin)->{
                java.nio.file.Path archive=staging.getParent().resolve("archive.tar.gz");
                Files.copy(tarGzArchive.toPath(),archive);
                verifyArchive(archive.toFile(),pin.toFile());
                extractTarGz(archive.toFile(),staging.toFile());
                // Pin the ABI with the extracted runtime before the atomic directory swap.
                Files.writeString(staging.resolve(platform.getNormalizedName()).resolve(".mcef-cef-commit"),javaCefCommitHash,StandardCharsets.UTF_8);
            });
        } catch (IOException e) {
            tarGzArchive.delete();
            throw e;
        }
        if (delete) {
            if (tarGzArchive.exists()) {
                tarGzArchive.delete();
            }
        }
    }

    /**
     * Des natifs sont installes quand la somme enregistree existe ET que le dossier de la plateforme contient quelque
     * chose. Sert a repartir hors ligne avec ce qui est deja la, et a ne pas croire installee une installation
     * interrompue (le dossier racine, lui, existe toujours : il est cree au demarrage).
     */
    public static boolean nativesInstalled(File mcefLibrariesPath, String platformName) {
        File somme = new File(mcefLibrariesPath, platformName + ".tar.gz.sha256");
        boolean complete=NativeInstallTransaction.complete(new File(mcefLibrariesPath, platformName).toPath(),platformName);
        return somme.isFile() && complete;
    }

    /** Offline fallback must not load a complete but ABI-incompatible runtime from an older commit. */
    static boolean nativesInstalledForCommit(File root,String platform,String commit){
        if(!nativesInstalled(root,platform)||commit==null||commit.isBlank())return false;
        java.nio.file.Path marker=root.toPath().resolve(platform).resolve(".mcef-cef-commit");
        try{return Files.isRegularFile(marker,java.nio.file.LinkOption.NOFOLLOW_LINKS)&&Files.readString(marker,StandardCharsets.UTF_8).trim().equals(commit);}
        catch(IOException e){return false;}
    }

    /** Compare le SHA-256 reel de l'archive a la somme publiee (premier mot du fichier, casse indifferente). */
    static void verifyArchive(File archive, File sha256File) throws IOException {
        String publiee = Files.readString(sha256File.toPath(), StandardCharsets.UTF_8).trim().split("\\s+")[0];
        String reelle;
        try (InputStream in = new FileInputStream(archive)) {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] tampon = new byte[65536];
            int n;
            while ((n = in.read(tampon)) != -1) {
                sha.update(tampon, 0, n);
            }
            reelle = HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        if (!reelle.equalsIgnoreCase(publiee)) {
            throw new IOException("Somme SHA-256 de " + archive.getName() + " differente de celle publiee");
        }
    }

    private static final long MAX_ARCHIVE_BYTES=1024L*1024*1024,MAX_CHECKSUM_BYTES=16384;
    private static void downloadFile(String urlString,File outputFile)throws IOException{
        URL url=new URL(urlString);
        if(!url.getProtocol().equals("https")&&!url.getProtocol().equals("http"))throw new IOException("Unsupported runtime download protocol");
        java.nio.file.Path target=outputFile.toPath().toAbsolutePath();
        HttpURLConnection connection=(HttpURLConnection)url.openConnection();
        java.nio.file.Path temp=Files.createTempFile(target.getParent(),"mcef-download-",".part");
        connection.setConnectTimeout(10_000);connection.setReadTimeout(15_000);
        long limit=outputFile.getName().endsWith(".sha256.temp")?MAX_CHECKSUM_BYTES:MAX_ARCHIVE_BYTES;
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(10);
        try{
            if(connection.getResponseCode()!=200)throw new IOException("HTTP "+connection.getResponseCode());
            long expected=connection.getContentLengthLong();if(expected>limit)throw new IOException("Native download exceeds size budget");
            long total=0;byte[] buffer=new byte[65536];
            try(InputStream in=new BufferedInputStream(connection.getInputStream());OutputStream out=Files.newOutputStream(temp)){
                int n;
                while((n=in.read(buffer))!=-1){
                    if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new IOException("Native download timeout");
                    total+=n;if(total>limit)throw new IOException("Native download exceeds size budget");
                    out.write(buffer,0,n);if(expected>0)MCEFDownloadListener.INSTANCE.setProgress((float)total/expected);
                }
            }
            if(total==0||(expected>=0&&expected!=total))throw new IOException("Incomplete native download");
            Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{connection.disconnect();Files.deleteIfExists(temp);}
    }

    static void extractTarGz(File tarGzFile, File outputDirectory) throws IOException {
        MCEFDownloadListener.INSTANCE.setTask("erinium_mcef.download.extract");

        outputDirectory.mkdirs();

        long fileSize = tarGzFile.length();
        long totalBytesRead = 0;int fileCount=0;

        try (TarArchiveInputStream tarInput = new TarArchiveInputStream(new GzipCompressorInputStream(new FileInputStream(tarGzFile)))) {
            TarArchiveEntry entry;
            while ((entry = tarInput.getNextTarEntry()) != null) {
                if(++fileCount>50_000||Thread.currentThread().isInterrupted())throw new IOException("Native archive entry limit");
                if (entry.isDirectory()) {
                    continue;
                }

                java.nio.file.Path root=outputDirectory.toPath().toAbsolutePath().normalize();
                java.nio.file.Path path=root.resolve(entry.getName()).normalize();
                if(!path.startsWith(root)||path.equals(root)||!entry.isFile()||entry.isSymbolicLink()||entry.isLink())throw new IOException("Unsafe native archive member");
                for(java.nio.file.Path part=path;part!=null&&part.startsWith(root);part=part.getParent())
                    if(Files.isSymbolicLink(part))throw new IOException("Symbolic link in native extraction path");
                File outputFile=path.toFile();Files.createDirectories(path.getParent());

                try (OutputStream outputStream = new FileOutputStream(outputFile)) {
                    byte[] buffer = new byte[4096];
                    int bytesRead;
                    while ((bytesRead = tarInput.read(buffer)) != -1) {
                        outputStream.write(buffer, 0, bytesRead);
                        totalBytesRead += bytesRead;if(totalBytesRead>2L*1024*1024*1024||Thread.currentThread().isInterrupted())throw new IOException("Native extraction limit");
                        float percentComplete = (((float) totalBytesRead / fileSize) / 2.6158204f); // Roughly the compression ratio
                        MCEFDownloadListener.INSTANCE.setProgress(percentComplete);
                        // Reuse fixed buffer: no allocation proportional to available().
                    }
                }
            }
        }

        MCEFDownloadListener.INSTANCE.setProgress(1.0f);
    }
}
