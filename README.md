# Erinium MCEF

Des pages web Chromium **dans Minecraft Forge 1.20.1**, pour d'autres mods : un écran plein écran, un pont entre la page
et le jeu, et des pages embarquées dans le mod qui les utilise.

> **Ce n'est pas le projet officiel.** C'est un fork de [MCEF](https://github.com/CinemaMod/mcef) 2.1.6 de
> **CinemaMod Group**, à qui revient l'essentiel du travail. Détail de ce qui a changé : [THIRD_PARTY.md](THIRD_PARTY.md).
> Ne signalez pas à CinemaMod un problème rencontré ici.

- Mod **client** : un serveur dédié n'en a pas besoin ; s'il l'a, le mod se charge et ne fait rien.
- Cadence des pages réglable : 30, 60 ou 120 images par seconde.
- Au premier lancement, Chromium (environ 110 à 140 Mio selon la plateforme) est téléchargé depuis les Releases du
  [fork de java-cef](https://github.com/JLSkyzer/erinium-java-cef) dans `mods/mcef-libraries`, et sa somme SHA-256 est
  vérifiée.
- Natifs compilés pour Windows, Linux et macOS (amd64 et arm64). La bibliothèque n'a été essayée que sous Windows amd64.

**Incompatible avec le MCEF officiel** et avec tout mod qui embarque java-cef : deux mods ne peuvent pas fournir le
paquet `org.cef`, le jeu refuse de démarrer.

## Construire

Il faut un JDK 17.

```powershell
.\gradlew build                  # compile, tests, jar dans build\libs
.\gradlew publishToMavenLocal    # fr.eriniumgroup:erinium_mcef:1.1.1 dans le dépôt Maven local
.\gradlew runTestClient          # essai en jeu par un second mod, verdict dans run-testclient\result.json
.\gradlew runTestServer          # essai sur serveur dédié (accepter d'abord l'EULA dans run-testserver\eula.txt)
```

L'essai client attend le français (`lang:fr_fr` dans `run-testclient\options.txt`).

Les classes `org.cef.*` sont copiées du fork par `tools\Synchroniser-JavaCef.ps1`.

## Télécharger

Les jars sont dans les [Releases](https://github.com/JLSkyzer/erinium-mcef/releases) du dépôt :
`erinium_mcef-<version>.jar` (à mettre dans `mods`) et `erinium_mcef-<version>-sources.jar`. La bibliothèque n'est
publiée ni sur CurseForge ni sur Modrinth.

## Dépendre de la bibliothèque depuis un mod Forge 1.20.1

Dans le `build.gradle` du mod, choisissez **une** des deux sources.

### Depuis les Releases GitHub (sans jeton)

```groovy
repositories {
    ivy {
        name = 'EriniumMcefReleases'
        url = 'https://github.com/JLSkyzer/erinium-mcef/releases/download'
        patternLayout {
            artifact 'v[revision]/[artifact]-[revision](-[classifier]).[ext]'
        }
        // Il n'y a que des jars, sans POM ni descripteur.
        metadataSources { artifact() }
        content { includeModule 'fr.eriniumgroup', 'erinium_mcef' }
    }
}

dependencies {
    implementation fg.deobf('fr.eriniumgroup:erinium_mcef:1.1.1')
}
```

### Ou depuis votre dépôt Maven local

Après `.\gradlew publishToMavenLocal` dans un clone de ce dépôt, remplacez le bloc `repositories` ci-dessus par :

```groovy
repositories {
    mavenLocal {
        content { includeModule 'fr.eriniumgroup', 'erinium_mcef' }
    }
}
```

### Dans les deux cas

```groovy
minecraft {
    runs {
        configureEach {
            // Les mixins de la bibliothèque sont écrits pour les noms du jeu livré : en développement, il faut
            // les ramener aux noms de vos mappings, sinon le jeu plante au démarrage.
            property 'mixin.env.remapRefMap', 'true'
            property 'mixin.env.refMapRemappingFile', "${projectDir}/build/createSrgToMcp/output.srg"
        }
    }
}
```

`META-INF/mods.toml` (ici pour un mod d'identifiant `monmod`) :

```toml
[[dependencies.monmod]]
    modId="erinium_mcef"
    mandatory=true
    versionRange="[1.1.1,2)"
    ordering="AFTER"
    side="CLIENT"
```

Avec `side="CLIENT"`, le serveur dédié de votre mod n'exige pas la bibliothèque. Dans ce cas, comme pour tout code
client, rien de ce qui se charge sur le serveur ne doit référencer `fr.eriniumgroup.mcef.client` ni `org.cef`.

Les joueurs installent les deux jars dans `mods`.

## Exemple : ouvrir une page

`src/main/java/com/example/monmod/client/DemoPage.java` :

```java
package com.example.monmod.client;

import com.google.gson.JsonObject;
import fr.eriniumgroup.mcef.client.web.ModPages;
import fr.eriniumgroup.mcef.client.web.WebScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "monmod", value = Dist.CLIENT)
public final class DemoPage {
    /** L'espace de noms du mod : assets/monmod/html/ et assets/monmod/lang/. */
    private static final ModPages PAGES = new ModPages("monmod");

    public static void open() {
        WebScreen[] screen = new WebScreen[1];
        screen[0] = new WebScreen(PAGES, Component.translatable("monmod.page.title"), "demo/index.html",
                // Appelé sur le fil du client à chaque window.cefQuery de la page.
                request -> {
                    JsonObject message = new JsonObject();
                    message.add("textes", PAGES.texts("monmod.page."));
                    screen[0].push(message.toString());
                });
        Minecraft.getInstance().setScreen(screen[0]);
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        // tell : la page s'ouvre après la fermeture de l'écran de discussion.
        event.getDispatcher().register(Commands.literal("mapage").executes(context -> {
            Minecraft.getInstance().tell(DemoPage::open);
            return 1;
        }));
    }
}
```

`src/main/resources/assets/monmod/html/demo/index.html` :

```html
<!DOCTYPE html>
<html>
<head><meta charset="utf-8"></head>
<body style="margin:0;background:#13252e;color:#fff;font:32px sans-serif">
<h1 id="titre"></h1>
<script>
  window.erinium = {
    recevoir: function (message) {
      document.getElementById('titre').textContent = message.textes['monmod.page.title'];
    }
  };
  window.cefQuery({ request: 'pret', onFailure: function () {} });
</script>
</body>
</html>
```

`assets/monmod/lang/en_us.json` (et `fr_fr.json` avec les mêmes clés) :

```json
{ "monmod.page.title": "Hello from my page" }
```

En jeu, `/mapage` ouvre la page ; Échap la ferme.

## L'API

| Classe | Rôle |
|---|---|
| `client.web.ModPages` | L'espace de noms d'un mod : `url(chemin)`, `owns(adresse)`, `textKeys(préfixe)`, `texts(préfixe)` |
| `client.web.WebScreen` | Page plein écran : souris, molette, clavier, Échap ; `push(json)`, `browser()` ; à surcharger : `closable()`, `escapeWithoutBrowser()`, `unavailableHint()`, `transparent()`, `renderUnder(...)`, `pagesReady()` |
| `client.web.WebBridge` | Pour dessiner soi-même une page (superposition, bloc écran) avec le même pont : `open(mod, chemin, transparent, gestionnaire)` et `close(navigateur)` |
| `client.MCEF` | Accès de plus bas niveau : `isInitialized()`, `scheduleForInit(...)`, `createBrowser(...)`, `get/setGuiFrameRate(...)`, `getClient()` |

### Côté page

- Les pages vivent sous `assets/<mod>/html/`, **noms de fichiers en minuscules**, à l'adresse `mod://<mod>/chemin`.
- Page vers jeu : `window.cefQuery({request: "texte", onFailure: ...})`. La réponse est immédiate et vide.
- Jeu vers page : `window.erinium.recevoir(message)`, appelé par `WebScreen#push`.
- Le pont ne répond qu'aux pages `mod://` du mod qui a ouvert le navigateur, et `push` n'envoie rien à une page qui
  n'en est pas une. Chaque mod a donc son espace de noms et ses propres gestionnaires.
- La touche Entrée n'envoie aucun caractère : la reconnaître à la touche (`keydown`). Pas de `<dialog>` modale.
- Échapper tout texte venu d'un serveur avant de l'insérer dans le document.
- Chromium est lancé avec `--disable-web-security` (hérité de MCEF) : une page qui parle au jeu ne doit charger ni
  script ni cadre distant.

## Réglages

`config/mcef/mcef.properties` (créé au premier lancement), partagé par tous les mods qui utilisent la bibliothèque :

| Clé | Défaut | Effet |
|---|---|---|
| `gui-frame-rate` | `60` | 30, 60 ou 120. 30 et 60 s'appliquent à chaud (`MCEF.setGuiFrameRate`) ; passer à 120 ou en revenir demande un redémarrage. Le 120 compose par le processeur et coûte nettement plus cher |
| `skip-download` | `false` | `true` : aucun accès réseau. Les natifs doivent déjà être là, sinon le jeu plante au démarrage |
| `download-mirror` | Releases du fork | Base des adresses `natifs-<commit>/<plateforme>.tar.gz`. L'adresse de MCEF officiel (`mcef-download.cinemamod.com`), restée dans les réglages d'un pack, est ignorée |
| `use-cache` | `true` | Cache de Chromium dans `mods/mcef-cache` |
| `user-agent` | `null` | Agent utilisateur imposé |

En développement, si `../build` existe à côté du dossier de jeu, les natifs vont dans `../build/mcef-libraries`.

## Publier une version

La version n'est écrite qu'à un endroit : `mod_version` dans `gradle.properties`. Pousser un tag `v<mod_version>`
lance le workflow [`release.yml`](.github/workflows/release.yml), qui construit, teste et crée la Release avec les
jars ; un tag qui ne correspond pas à `mod_version` fait échouer le workflow.

## Licence

LGPL-2.1-or-later (voir [LICENSE](LICENSE)). java-cef et CEF sont sous licence BSD (voir [LICENSES](LICENSES)).

## Windows native package — SDK integration (29/12/2026)

The Java classes copied from the CEF fork are unchanged at commit 5db0caaa1e54cec2842573e8014de59b1d14e8f5. All six platform builds and their checksum companions succeeded in the [public native release](https://github.com/JLSkyzer/erinium-java-cef/releases/tag/natifs-5db0caaa1e54cec2842573e8014de59b1d14e8f5). The exact public Windows x64 archive was downloaded, checksum verified and qualified in a real Forge client. MCEF 1.1.2 supersedes the earlier 1.1.1 without overwriting its release. SHA-256: 639904A9C99D326A567F08B7DC692AC131FB7E0ADAB6D8C3E0C1A5DC6E144E58.

For an offline Windows installation, after comparing SHA-256, extract the archive to the game's mods/mcef-libraries/ so windows_amd64/jcef.dll and .mcef-cef-commit are under that directory. Copy windows_amd64.tar.gz.sha256 beside the windows_amd64 directory. Do not mix the files with an old runtime. The optional skip-download=true in config/mcef/mcef.properties disables network downloads when the runtime was installed deliberately. Automatic online installation uses the fork's natifs-<commit> archive when available; the downloader marks the exact commit atomically with the extracted runtime, and automatic offline fallback refuses an old/missing ABI marker. Linux/macOS natives have not been qualified in this Windows run. Pages are local only.

Pour installer hors ligne sous Windows x64, vérifier la somme SHA-256, extraire l'archive dans mods/mcef-libraries/ (le dossier windows_amd64 contient jcef.dll et .mcef-cef-commit), puis mettre le .sha256 à côté du dossier. Ne pas mélanger avec les anciennes bibliothèques. skip-download=true dans config/mcef/mcef.properties désactive le téléchargement lorsque l'installation a été effectuée volontairement. En mode automatique, le cache hors ligne doit correspondre au commit embarqué ; sinon un écran de secours est préféré à un chargement incompatible. Les natives Linux/macOS n'ont pas été qualifiées lors de cet essai Windows ; pages locales uniquement.

### Validation MCEF 1.1.2 / 29 December 2026

77 unit tests passed (no failures, errors or skips). Compared with the prior qualified 1.1.1 local JAR, all 229 class entries and 239 of 241 file entries are byte-identical; only MANIFEST.MF and mods.toml changed for the version. After updating the CEF pin, all 229 class entries remain byte-identical; only the pin resource and manifest differ from the previously qualified 1.1.2 JAR. The exact local 1.1.2 JAR passed real Forge consumer startup from the public Windows x64 release, then with the network mirror unavailable. The same seven EriAPI Studio formats, live native previews and model animation were checked in both passes. SHA-256: 7934ECD09BFF537CEFF1CD649B1E09C4BDE99D6F68FC4AF73C56848014E83C81. Runtime compatibility outside Windows x64 is not claimed from CI compilation or this Windows verification.


The [published MCEF 1.1.2 JAR](https://github.com/JLSkyzer/erinium-mcef/releases/tag/v1.1.2) SHA-256 62304B52D607E7F04F0D7CD0E428086D30FDB81728BA38A0A227FE5826E676D9 was downloaded and compared to the locally qualified artifact. All 229 classes were byte-identical; only two text resources used LF instead of CRLF. The exact public JAR was then tested successfully with the public CEF Windows x64 runtime and offline fallback, including all seven EriAPI Studio formats. No other runtime combination is claimed.
