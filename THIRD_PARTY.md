# Composants tiers

Erinium MCEF est un **fork non officiel** de [MCEF](https://github.com/CinemaMod/mcef) (Minecraft Chromium Embedded
Framework) de **CinemaMod Group**. Il n'est ni publié, ni approuvé, ni maintenu par CinemaMod : ne signalez pas à
CinemaMod un problème rencontré avec cette bibliothèque.

| Composant | Où | Licence | Provenance |
|---|---|---|---|
| **MCEF** 2.1.6-1.20.1 (CinemaMod Group) | `src/main/java/fr/eriniumgroup/mcef/` | LGPL-2.1-or-later (`LICENSES/MCEF-LGPL-2.1.txt`) | https://github.com/CinemaMod/mcef, tag `2.1.6-1.20.1`, commit `7fc25446bb8fcace1e10026264cc352e20d9b8b8` |
| **java-cef** (classes Java `org.cef.*`) | `src/jcef/java/` | BSD (`LICENSES/java-cef-BSD.txt`) | fork https://github.com/JLSkyzer/erinium-java-cef, branche `erinium/2.1.6`, commit exact dans `src/jcef/java-cef-commit.txt` ; issu de https://github.com/CinemaMod/java-cef, commit `a78e832f9f13c2c688caea3d04d8b84fcd238d94` |
| **CEF / Chromium** 116.0.27 (natifs) | téléchargés à l'exécution, non versionnés | BSD | compilés par la CI du fork java-cef, publiés dans ses Releases |

La bibliothèque dans son ensemble est distribuée sous **LGPL-2.1-or-later** (`LICENSE`).

## Modifications apportées à MCEF (décembre 2026)

### Structure

- Paquets renommés : `com.cinemamod.mcef` devient `fr.eriniumgroup.mcef.client`, et `com.cinemamod.mcef.mixins` devient
  `fr.eriniumgroup.mcef.mixin.client`. Identifiant de mod `erinium_mcef` au lieu de `mcef`.
- Seule la cible Forge 1.20.1 est construite. Retirés : les modules Fabric et NeoForge (points d'entrée,
  `MCEFInitEvent`), les classes d'exemple (`ExampleScreen`, `MCEFExampleMod`).
- Point d'entrée `EriniumMcef` vide, `displayTest="IGNORE_ALL_VERSION"` : mod client, sans effet sur la connexion.
- Configuration des mixins réécrite (`erinium_mcef.mixins.json`, `compatibilityLevel` `JAVA_16` au lieu de `JAVA_17`).

Conservés tels quels : l'emplacement des natifs (`mods/mcef-libraries`), du cache (`mods/mcef-cache`) et de la
configuration (`config/mcef/mcef.properties`).

### Fichiers de MCEF modifiés

| Fichier | Modification |
|---|---|
| `MCEF` | Cadence des pages 30/60/120 (`get/setGuiFrameRate`, registre des navigateurs vivants, pilotage externe des images). Le commit de java-cef se lit dans la propriété `mcef.java.cef.commit` puis dans une ressource de la bibliothèque, au lieu des manifestes de tous les jars et d'un sous-module git |
| `CefUtil` | En cadence 120 : composition logicielle et pilotage externe des images, décidés au démarrage |
| `MCEFBrowser` | Cadence posée à la première peinture, images demandées par le jeu en 120, compteur de peintures |
| `MCEFSettings` | Clé `gui-frame-rate` ; miroir de téléchargement remplacé par les Releases du fork ; une clé absente garde sa valeur par défaut |
| `MCEFDownloader` | Adresses `natifs-<commit>/<plateforme>.tar.gz` ; somme SHA-256 réelle de l'archive vérifiée ; somme enregistrée seulement après une extraction réussie ; les erreurs remontent à l'appelant ; installation existante reconnue ; tâches affichées par des clés de traduction |
| `ModScheme` | Le nom de ressource ne commence plus par `/` (sinon introuvable par un chargeur de classes) ; les chemins contenant `..` sont refusés |
| `internal/MCEFDownloaderMenu` | Titre et tâches traduits (français, anglais) |
| `mixin/client/CefDownloadMixin` | Toute erreur du fil d'installation déclare l'échec au lieu de bloquer l'écran ; `skip-download=true` ne touche plus au réseau ; hors ligne, les natifs déjà installés servent ; natifs absents retéléchargés |
| `mixin/client/CefRenderUpdateMixin` | Demande les images en cadence 120 |
| `mixin/client/CefWindowsShutdownMixin` | N'achève que les `jcef_helper` enfants du jeu ; l'original arrêtait par nom tous ceux de la machine |

`MCEFApp`, `MCEFClient`, `MCEFDragContext`, `MCEFPlatform`, `MCEFRenderer`, `MIMEUtil`,
`internal/MCEFDownloadListener`, `listeners/*` et `mixin/client/CefInitMixin` ne changent que de paquet (et de
commentaires).

### Fichiers ajoutés par Erinium

- `client/GuiFrameRate`, `client/ExternalFramePacer`, `client/PaintRateMeter`, `client/JcefProcesses`,
  `client/ModSchemePaths`.
- L'API des pages : `client/web/ModPages`, `client/web/WebScreen`, `client/web/WebBridge`.

## Modifications apportées à java-cef

Elles sont publiques dans le [fork](https://github.com/JLSkyzer/erinium-java-cef) :

- `CefBrowser_N` (Java, C++, en-tête) : `setWindowlessFrameRate`, `getWindowlessFrameRate`, `sendExternalBeginFrame`,
  `setExternalBeginFrameForNewBrowsers` ;
- `CMakeLists.txt`, le workflow de compilation des natifs et un script de compilation Windows.
