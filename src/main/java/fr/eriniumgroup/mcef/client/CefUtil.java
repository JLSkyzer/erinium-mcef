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
import org.cef.CefApp;
import org.cef.browser.CefBrowser_N;
import org.cef.CefClient;
import org.cef.CefSettings;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * This class mostly just interacts with org.cef.* for internal use in {@link MCEF}
 */
final class CefUtil {
    private CefUtil() {
    }

    private static boolean init;
    private static CefApp cefAppInstance;
    private static CefClient cefClientInstance;

    private static final Path CACHE_PATH = Minecraft.getInstance().gameDirectory
            .toPath()
            .resolve("mods")
            .resolve("mcef-cache");

    private static void setUnixExecutable(File file) {
        Set<PosixFilePermission> perms = new HashSet<>();
        perms.add(PosixFilePermission.OWNER_READ);
        perms.add(PosixFilePermission.OWNER_WRITE);
        perms.add(PosixFilePermission.OWNER_EXECUTE);

        try {
            Files.setPosixFilePermissions(file.toPath(), perms);
        } catch (IOException e) {
            MCEF.getLogger().error("Failed to set " + file + " as executable.", e);
        }
    }

    static boolean init() {
        MCEFPlatform platform = MCEFPlatform.getPlatform();

        // Ensure binaries are executable
        if (platform.isLinux()) {
            File jcefHelperFile = new File(System.getProperty("mcef.libraries.path"), platform.getNormalizedName() + "/jcef_helper");
            setUnixExecutable(jcefHelperFile);
        } else if (platform.isMacOS()) {
            File mcefLibrariesPath = new File(System.getProperty("mcef.libraries.path"));
            File jcefHelperFile = new File(mcefLibrariesPath, platform.getNormalizedName() + "/jcef_app.app/Contents/Frameworks/jcef Helper.app/Contents/MacOS/jcef Helper");
            File jcefHelperGPUFile = new File(mcefLibrariesPath, platform.getNormalizedName() + "/jcef_app.app/Contents/Frameworks/jcef Helper (GPU).app/Contents/MacOS/jcef Helper (GPU)");
            File jcefHelperPluginFile = new File(mcefLibrariesPath, platform.getNormalizedName() + "/jcef_app.app/Contents/Frameworks/jcef Helper (Plugin).app/Contents/MacOS/jcef Helper (Plugin)");
            File jcefHelperRendererFile = new File(mcefLibrariesPath, platform.getNormalizedName() + "/jcef_app.app/Contents/Frameworks/jcef Helper (Renderer).app/Contents/MacOS/jcef Helper (Renderer)");
            setUnixExecutable(jcefHelperFile);
            setUnixExecutable(jcefHelperGPUFile);
            setUnixExecutable(jcefHelperPluginFile);
            setUnixExecutable(jcefHelperRendererFile);
        }

        String[] cefSwitches = new String[]{
                "--autoplay-policy=no-user-gesture-required",
                "--enable-widevine-cdm" // https://canary.discord.com/channels/985588552735809696/992495232035868682/1151704612924039218
                // TODO: should probably make this configurable
                //       based off this page: https://magpcss.org/ceforum/viewtopic.php?f=6&t=11672
                //       it seems the solution to the white screen is to add the "--disable-gpu" switch
                //       but that shouldn't be done on all devices, so either we need to figure out a pattern and setup code to add the switch based off that, or add it as a config, if that is the case
        };

        // Cadence 120 : pilotage externe des images + composition logicielle (CEF plafonne a 60 en composition GPU,
        // mesure). Decide ici, une fois : un changement de mode exige un redemarrage du jeu.
        boolean externalFrames = MCEF.getGuiFrameRate().needsExternalFrames();
        if (externalFrames) {
            java.util.List<String> all = new java.util.ArrayList<>(java.util.Arrays.asList(cefSwitches));
            all.add("--disable-gpu");
            all.add("--disable-gpu-compositing");
            all.add("--disable-frame-rate-limit");
            cefSwitches = all.toArray(new String[0]);
        }

        final int debugPort=DevToolsPortPolicy.port(net.minecraftforge.fml.loading.FMLEnvironment.production,System.getProperty("mcef.devtools.port"));
        if(debugPort!=0){
            var debugSwitches=new java.util.ArrayList<>(java.util.Arrays.asList(cefSwitches));
            debugSwitches.add("--remote-debugging-address=127.0.0.1");
            cefSwitches=debugSwitches.toArray(new String[0]);
        }
        // Browser-enforced origins: standard, secure, display-isolated, CORS/fetch enabled, no CSP bypass.
        CefApp.addAppHandler(new org.cef.handler.CefAppHandlerAdapter(cefSwitches) {
            @Override public void onRegisterCustomSchemes(org.cef.callback.CefSchemeRegistrar registrar) {
                if (!registrar.addCustomScheme("mod", true, false, true, true, true, false, true))
                    MCEF.getLogger().error("Could not register the isolated mod scheme");
            }
        });
        if (!CefApp.startup(cefSwitches)) {
            return false;
        }

        MCEF.setExternalFrames(externalFrames && CefBrowser_N.setExternalBeginFrameForNewBrowsers(true));
        if (externalFrames && !MCEF.isExternalFrames()) {
            MCEF.getLogger().warn("Natif sans pilotage externe des images : cadence 120 indisponible, 60 applique.");
        }

        MCEFSettings settings = MCEF.getSettings();

        CefSettings cefSettings = new CefSettings();
        cefSettings.windowless_rendering_enabled = true;
        cefSettings.remote_debugging_port=debugPort;
        if(debugPort!=0)MCEF.getLogger().info("Dev-only requested loopback DevTools port {}",debugPort);
        if (settings.isUsingCache()) cefSettings.cache_path = CACHE_PATH.toAbsolutePath().toString(); // jcef wants an absolute path, so make sure it's absolute
        cefSettings.background_color = cefSettings.new ColorType(0, 255, 255, 255);
        // Set the user agent if there's one defined in MCEFSettings
        if (!Objects.equals(settings.getUserAgent(), "null")) {
            cefSettings.user_agent = settings.getUserAgent();
        } else {
            // If there is no custom defined user agent, set a user agent product.
            // Work around for Google sign-in "This browser or app may not be secure."
            cefSettings.user_agent_product = "MCEF/2";
        }

        cefAppInstance = CefApp.getInstance(cefSwitches, cefSettings);
        cefClientInstance = cefAppInstance.createClient();

        return init = true;
    }

    static void shutdown(){
        init=false;
        var client=cefClientInstance;var app=cefAppInstance;cefClientInstance=null;cefAppInstance=null;
        try{if(client!=null)client.dispose();}finally{if(app!=null)app.dispose();}
    }

    static boolean isInit() {
        return init;
    }

    static CefApp getCefApp() {
        return cefAppInstance;
    }

    static CefClient getCefClient() {
        return cefClientInstance;
    }
}
