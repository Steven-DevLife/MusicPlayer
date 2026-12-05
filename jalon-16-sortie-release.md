# Jalon 16 : préparer la sortie

Tu m'as laissé choisir, voici pourquoi je commence par là plutôt que par le widget ou Android Auto : une application qui n'a pas d'icône à elle, qui se fige sur un fichier illisible, ou qu'on ne peut pas construire en version signée **ne peut pas être partagée**. Ce jalon rend l'app **installable par d'autres personnes** : sur le téléphone d'un ami, sur GitHub, et plus tard sur le Play Store si tu le veux.

Au programme :
1. une **icône** à toi (adaptative, avec la version monochrome d'Android 13 et plus) ;
2. une **icône de notification** cohérente ;
3. la **lecture qui ne se fige plus** quand un fichier est cassé ou illisible ;
4. une **sauvegarde Android désactivée** (elle restaurerait de fausses données, voir plus bas) ;
5. la **version release** : signée, allégée (R8), prête à installer ;
6. une **checklist de tests** et la publication sur GitHub.

Pas de changement de base de données : **pas de migration, pas de désinstallation** (sauf pour tester l'installation release, voir plus bas).

Fichiers concernés :

| Fichier | Action |
|---|---|
| `res/drawable/ic_launcher_background.xml` | remplacer |
| `res/drawable/ic_launcher_foreground.xml` | remplacer |
| `res/drawable/ic_launcher_monochrome.xml` | créer |
| `res/mipmap-anydpi*/ic_launcher.xml` et `ic_launcher_round.xml` | modifier |
| `res/drawable/media3_notification_small_icon.xml` | créer |
| `res/values/strings.xml` | vérifier |
| `AndroidManifest.xml` | 1 attribut |
| `player/MusicService.kt` | 1 méthode |
| `app/build.gradle.kts` | signature, release, dépendance en moins |
| `app/proguard-rules.pro` | remplacer |
| `.gitignore` | 1 ligne |

---

## 1. L'icône de l'application

Le disque vinyle de l'écran de bienvenue devient l'icône, dessiné en code : rien à importer, et net à toutes les tailles.

Cherche dans le projet (`Ctrl+Shift+N`, tape `ic_launcher`) les fichiers existants du modèle Android Studio. Selon ta version, le premier vit dans `res/drawable/` et/ou `res/drawable-v24/` : **remplace le contenu de chaque exemplaire** de ces deux fichiers.

**`ic_launcher_background.xml`** (fond sombre) :

```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#0B0B0C"
        android:pathData="M0,0h108v108h-108z" />
</vector>
```

**`ic_launcher_foreground.xml`** (le disque, bien à l'intérieur de la zone visible du masque) :

```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">

    <!-- Disque -->
    <path
        android:fillColor="#1A1A1D"
        android:pathData="M54,54m-30,0a30,30 0,1 1,60 0a30,30 0,1 1,-60 0" />

    <!-- Sillons -->
    <path
        android:fillColor="#00000000"
        android:strokeColor="#33FFFFFF"
        android:strokeWidth="0.6"
        android:pathData="M54,54m-26,0a26,26 0,1 1,52 0a26,26 0,1 1,-52 0" />
    <path
        android:fillColor="#00000000"
        android:strokeColor="#33FFFFFF"
        android:strokeWidth="0.6"
        android:pathData="M54,54m-22,0a22,22 0,1 1,44 0a22,22 0,1 1,-44 0" />
    <path
        android:fillColor="#00000000"
        android:strokeColor="#33FFFFFF"
        android:strokeWidth="0.6"
        android:pathData="M54,54m-18,0a18,18 0,1 1,36 0a18,18 0,1 1,-36 0" />

    <!-- Étiquette crème et point orange -->
    <path
        android:fillColor="#FFF6EE"
        android:pathData="M54,54m-11,0a11,11 0,1 1,22 0a11,11 0,1 1,-22 0" />
    <path
        android:fillColor="#FB8A3C"
        android:pathData="M54,54m-4,0a4,4 0,1 1,8 0a4,4 0,1 1,-8 0" />
</vector>
```

**`ic_launcher_monochrome.xml`** (nouveau, pour les « icônes thématiques » d'Android 13 et plus, qui prennent la couleur du fond d'écran) :

```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <!-- Disque, avec un trou pour l'étiquette et un point au centre -->
    <path
        android:fillColor="#FFFFFFFF"
        android:fillType="evenOdd"
        android:pathData="M54,54m-30,0a30,30 0,1 1,60 0a30,30 0,1 1,-60 0 M54,54m-11,0a11,11 0,1 1,22 0a11,11 0,1 1,-22 0 M54,54m-4,0a4,4 0,1 1,8 0a4,4 0,1 1,-8 0" />
</vector>
```

Ensuite ouvre `ic_launcher.xml` **et** `ic_launcher_round.xml` (dans `res/mipmap-anydpi-v26/` ou `res/mipmap-anydpi/`). Ils doivent contenir ceci (ajoute la ligne `monochrome` si elle manque) :

```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
```

Les anciennes images `.webp` des dossiers `mipmap-hdpi`, `mipmap-xhdpi`, etc. ne servent plus : ton application demande Android 8 minimum (API 26), qui utilise toujours les icônes adaptatives. Tu peux les laisser.

## 2. L'icône de notification

Media3 utilise une icône du nom de `media3_notification_small_icon` pour la notification de lecture : en créant une ressource du même nom, la tienne la remplace. Crée `res/drawable/media3_notification_small_icon.xml` :

```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <!-- Anneau de disque avec un point central (les icônes de notification sont monochromes) -->
    <path
        android:fillColor="#FFFFFFFF"
        android:fillType="evenOdd"
        android:pathData="M12,12m-10,0a10,10 0,1 1,20 0a10,10 0,1 1,-20 0 M12,12m-7.5,0a7.5,7.5 0,1 1,15 0a7.5,7.5 0,1 1,-15 0 M12,12m-3,0a3,3 0,1 1,6 0a3,3 0,1 1,-6 0" />
</vector>
```

## 3. Le nom de l'application

Dans `res/values/strings.xml`, vérifie que la ligne est :

```xml
<string name="app_name">MusicPlayer</string>
```

## 4. `AndroidManifest.xml` : désactiver la sauvegarde Android

Dans la balise `<application ...>`, mets :

```xml
android:allowBackup="false"
```

Pourquoi : la sauvegarde automatique d'Android copierait ta base de données (favoris, playlists, historique) sur un nouveau téléphone. Mais ces données référencent les morceaux par l'**identifiant interne d'Android (MediaStore)**, qui change d'un appareil à l'autre : tes favoris pointeraient alors vers de **mauvais morceaux**. Mieux vaut ne rien restaurer que restaurer de fausses données. (Une vraie sauvegarde exportable, par exemple en JSON, serait un bon jalon plus tard.)

Le modèle Android Studio ajoute aussi `android:fullBackupContent` et `android:dataExtractionRules` : tu peux les laisser, ils sont sans effet quand `allowBackup` est à `false`.

## 5. `player/MusicService.kt` : la lecture ne se fige plus

Aujourd'hui, si un fichier est supprimé, corrompu ou dans un format que le téléphone ne lit pas, le lecteur passe en erreur et **s'arrête** sans rien dire. On ajoute : en cas d'erreur, il passe au morceau suivant.

Ajoute cet import :

```kotlin
import androidx.media3.common.PlaybackException
```

Et cette méthode dans l'objet `persistListener` :

```kotlin
        // Fichier supprimé, corrompu ou illisible : on saute au morceau suivant au lieu de se figer
        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Erreur de lecture (${error.errorCodeName})", error)
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            }
        }
```

S'il n'y a pas de morceau suivant, la lecture s'arrête, ce qui évite de tourner en boucle si tous les fichiers sont illisibles.

## 6. `app/build.gradle.kts` : release signée et allégée

**a)** Tout en haut du fichier (avant le bloc `plugins`), ajoute :

```kotlin
import java.util.Properties
```

**b)** Après le bloc `plugins { ... }` et avant `android { ... }`, ajoute la lecture des paramètres de signature :

```kotlin
// Paramètres de signature : dans un fichier à part, jamais envoyé sur GitHub (voir plus bas)
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
```

**c)** Dans `android { ... }`, vérifie le numéro de version dans `defaultConfig` (il augmente à chaque version publiée, `versionCode` doit toujours croître) :

```kotlin
        versionCode = 1
        versionName = "1.0.0"
```

**d)** Toujours dans `android { ... }`, ajoute (ou complète) `signingConfigs` et `buildTypes` :

```kotlin
    signingConfigs {
        create("release") {
            if (keystoreProperties.isNotEmpty()) {
                storeFile = file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true          // R8 : réduit et optimise le code
            isShrinkResources = true        // supprime les ressources inutilisées
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystoreProperties.isNotEmpty()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
```

Le modèle contient déjà un bloc `buildTypes { release { ... } }` avec `isMinifyEnabled = false` : **modifie-le au lieu d'en ajouter un deuxième**.

**e)** Supprime la dépendance devenue inutile (le chargement des pochettes est fait par ton propre code depuis le jalon 5) :

```kotlin
implementation(libs.coil.compose)      // <-- supprime cette ligne
```

(et la ligne `coil-compose` dans `libs.versions.toml`, ainsi que `coil` dans `[versions]`, si tu veux faire propre). Sync ensuite.

## 7. `app/proguard-rules.pro` (remplace le contenu)

```
# Room, Media3, Compose et AndroidX fournissent leurs propres règles.
# On garde seulement les numéros de ligne pour pouvoir lire les rapports de plantage.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
```

## 8. Créer ta clé de signature

Une application Android doit être **signée** avec une clé que toi seul possèdes. Les mises à jour futures devront être signées avec **la même clé** : si tu la perds, tu ne pourras plus mettre à jour l'app auprès de ceux qui l'ont installée (et sur le Play Store, c'est très difficile à récupérer). **Sauvegarde le fichier et le mot de passe à deux endroits.**

**Méthode avec Android Studio** (la plus simple) : menu **Build → Generate Signed App Bundle / APK…** → APK → **Create new…** :
- *Key store path* : un dossier **hors du projet**, par exemple `C:\Keys\musicplayer.jks` ;
- choisis un mot de passe pour le keystore et un pour la clé (note-les) ;
- *Alias* : `musicplayer` ;
- *Validity* : 25 ans ou plus ;
- remplis ton nom dans *Certificate*.

Ferme ensuite l'assistant sans compiler (on le fera en ligne de commande).

**Méthode ligne de commande** (alternative), dans le terminal d'Android Studio :

```
"C:\Program Files\Android\Android Studio\jbr\bin\keytool" -genkeypair -v -keystore C:\Keys\musicplayer.jks -alias musicplayer -keyalg RSA -keysize 2048 -validity 10000
```

(Adapte le chemin de `jbr` à ton installation.)

Crée ensuite à la **racine du projet** (à côté de `settings.gradle.kts`) le fichier **`keystore.properties`** :

```
storeFile=C:\\Keys\\musicplayer.jks
storePassword=TON_MOT_DE_PASSE_KEYSTORE
keyAlias=musicplayer
keyPassword=TON_MOT_DE_PASSE_CLE
```

Les doubles `\\` sont voulus (écriture des chemins Windows dans ce type de fichier).

**Ajoute `keystore.properties` à ton `.gitignore`** (il contient tes mots de passe) :

```gitignore
keystore.properties
```

Le `.gitignore` du guide GitHub exclut déjà `*.jks` et `*.keystore`. **Vérifie avec `git status` qu'aucun de ces fichiers n'apparaît avant de faire un commit.**

## 9. Construire la version release

Dans le terminal d'Android Studio, à la racine du projet :

```
gradlew assembleRelease
```

L'APK signé est créé dans `app\build\outputs\apk\release\app-release.apk`. C'est ce fichier que tu peux envoyer à un ami (par WhatsApp, Bluetooth, clé USB) : il l'installe en autorisant « sources inconnues ».

Pour un dépôt sur le **Play Store**, il faut un **App Bundle** :

```
gradlew bundleRelease
```

Fichier créé : `app\build\outputs\bundle\release\app-release.aab`.

**Si le build release échoue** à cause de R8 (« Missing class… »), copie-moi le message complet : en général, une ligne `-dontwarn` ou `-keep` règle le problème.

## 10. Tester la version release (étape à ne pas sauter)

La réduction du code (R8) peut casser une application qui marche très bien en mode debug. Il faut donc **tester l'APK release**, pas seulement la version de développement.

1. **Désinstalle** l'app du téléphone (la version release a une signature différente de la version debug : Android refuse de l'installer par-dessus).
2. Installe l'APK release : branche le téléphone, puis `adb install -r app\build\outputs\apk\release\app-release.apk` (le programme `adb` est dans `%LOCALAPPDATA%\Android\Sdk\platform-tools\`), ou copie le fichier sur le téléphone et ouvre-le.
3. Parcours **toutes les fonctions**, avec cette checklist :

| Fonction | À vérifier |
|---|---|
| Premier lancement | 3 écrans, permission, analyse du scan |
| Bibliothèque | Morceaux, Albums, Artistes, Dossiers et leurs pages de détail |
| Lecture | Lecture, pause, suivant, précédent, barre de progression, aléatoire, répéter |
| Arrière-plan | Musique écran éteint, notification, contrôles de l'écran verrouillé, casque Bluetooth |
| Playlists et favoris | Créer, ajouter, retirer, supprimer, favoris |
| File d'attente | Ouvrir, réorganiser, retirer, reprise au redémarrage |
| Recherche | Titre, artiste, album, dossier, accents |
| Accueil | Mix du jour, récemment joués, plus écoutés |
| Paroles | Collées, importées, intégrées aux tags, en ligne, défilement synchronisé |
| Égaliseur et minuteur | Préréglages, basses, fondu, fin de morceau |
| Réglages | Thème, mode des paroles, régénérer le mix, effacer l'historique |
| Thèmes et écrans | Clair, sombre, paysage, texte agrandi |
| Fichier illisible | Un fichier audio corrompu est sauté (étape 5) |

4. Test de robustesse rapide (un « singe » appuie au hasard sur l'écran pendant quelques minutes, ce qui révèle des plantages que tu ne penserais pas à provoquer) :

```
adb shell monkey -p com.stevendevlife.musicplayer --throttle 200 2000
```

Si l'app plante, copie-moi l'erreur de Logcat (filtre `package:mine level:error`).

5. Vérification de la qualité du code par Android :

```
gradlew lintRelease
```

Le rapport est dans `app\build\reports\lint-results-release.html`. Regarde surtout les **erreurs** (pas les avertissements) et dis-moi celles que tu ne comprends pas.

6. Pour qu'une autre personne essaie : prête-lui l'APK et note ce qu'elle trouve confus. C'est le test le plus utile.

## 11. Publier sur GitHub

1. Mets à jour le `README.md` : fonctionnalités (paroles, égaliseur, minuteur, réglages), captures d'écran de l'app réelle, feuille de route.
2. Fais le commit et le tag de la version :

```
git add .
git commit -m "Jalon 16 : icône, robustesse de lecture, version release signée"
git tag v1.0.0
git push --tags
git push
```

3. Sur la page du dépôt GitHub : **Releases → Draft a new release** → choisis le tag `v1.0.0`, ajoute un titre et quelques lignes décrivant les fonctions, puis **glisse `app-release.apk`** dans la zone des fichiers → **Publish release**. N'importe qui peut alors télécharger ton application depuis ton dépôt.

**Ne publie jamais** `keystore.properties`, le fichier `.jks`, ni tes mots de passe.

## 12. Et le Play Store ?

Possible, mais ce n'est pas obligatoire. Il faut un compte développeur (frais d'inscription uniques), un fichier `.aab` (étape 9), une fiche de présentation (description, captures d'écran, icône 512×512), un questionnaire de classification, une déclaration sur les données collectées (ton app contacte lrclib.net pour les paroles : à indiquer) et une **politique de confidentialité** accessible par un lien. Les règles de Google changent régulièrement, notamment pour les nouveaux comptes personnels (phase de test fermé obligatoire avant la publication) : vérifie les conditions actuelles sur la documentation officielle avant de t'engager. Dis-moi si tu veux que je t'aide à préparer cette partie.

---

## Si ça ne marche pas

- **L'icône ne change pas** : désinstalle puis réinstalle l'app (le lanceur met l'icône en cache). Vérifie aussi que `ic_launcher.xml` et `ic_launcher_round.xml` référencent bien tes trois drawables.
- **`Unresolved reference` ou erreur de ressource sur `ic_launcher_foreground`** : il existe deux exemplaires du fichier (`drawable` et `drawable-v24`) : remplace-les tous les deux.
- **La notification garde l'ancienne icône** : vérifie le nom exact `media3_notification_small_icon` (sans faute), fais *Build → Clean Project*, puis relance.
- **`assembleRelease` échoue avec « keystore »** : vérifie les chemins et mots de passe dans `keystore.properties` (doubles `\\`, pas d'espace en trop).
- **« App not installed » à l'installation du release** : la version debug est encore installée : désinstalle-la d'abord.
- **L'APK n'est pas signé** (`app-release-unsigned.apk`) : `keystore.properties` est introuvable ou vide, donc la signature n'a pas été appliquée.
- **L'app release plante au démarrage alors que la debug marche** : R8 a retiré une classe nécessaire. Copie-moi l'erreur de Logcat (`package:mine level:error`) et on ajoute la règle qu'il faut.
- **`Unresolved reference: PlaybackException`** : vérifie l'import (`androidx.media3.common.PlaybackException`).
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté, et je n'ai pas pu construire ni installer l'APK release depuis ici.

## Prochain jalon

Dis-moi quand l'APK release tourne. Voici les suites possibles, par ordre d'utilité :
1. **Tests automatiques** sur la logique pure (lecteur de fichiers `.lrc`, recherche, mix du jour) : ils protègent contre les régressions quand tu modifies le code, et c'est un bon point pour ton CV.
2. **Reprise par le casque ou la notification** quand l'app a été fermée : le bouton lecture du casque Bluetooth relance la dernière file là où tu l'avais laissée.
3. **Widget** d'écran d'accueil (titre en cours, lecture, suivant).
4. **Sauvegarde exportable** des playlists et favoris (fichier JSON), pour changer de téléphone sans rien perdre.
5. **Android Auto** (parcourir la bibliothèque depuis la voiture).
6. **Version en anglais** (déplacer les textes dans `strings.xml`).
