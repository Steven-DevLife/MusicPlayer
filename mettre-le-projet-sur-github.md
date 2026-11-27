# Mettre le projet MusicPlayer sur GitHub

Guide pour Windows et Android Studio. Tout se fait dans l'onglet **Terminal** d'Android Studio (en bas), ou dans PowerShell, depuis le dossier du projet (`C:\PROJECTS\AndroidProject\MusicPlayer`).

---

## 1. Avant de commencer : vérifier ce qui ne doit PAS être publié

Ne publie jamais :
- `local.properties` (contient le chemin de ton SDK, et parfois des clés) ;
- un fichier de signature (`*.jks`, `*.keystore`) et ses mots de passe ;
- des clés d'API ou des mots de passe écrits dans le code (quand tu ajouteras le backend, les mettre dans `local.properties` et les lire depuis Gradle) ;
- les dossiers générés (`build/`, `.gradle/`, `.idea/`).

Android Studio crée déjà un `.gitignore` à la racine. Ouvre-le et vérifie qu'il contient au moins ces lignes (ajoute celles qui manquent) :

```gitignore
*.iml
.gradle/
/local.properties
/.idea/
.DS_Store
/build/
/captures/
.externalNativeBuild/
.cxx/
*.apk
*.aab
*.jks
*.keystore
```

Garde en revanche dans le dépôt : `gradle/wrapper/gradle-wrapper.jar`, `gradlew` et `gradlew.bat` (ils permettent à n'importe qui de compiler ton projet).

---

## 2. Installer et configurer Git

1. Vérifie que Git est installé : dans le terminal, tape `git --version`. S'il n'est pas reconnu, installe « Git for Windows » depuis git-scm.com (garde les options par défaut, y compris *Git Credential Manager* qui gère la connexion à GitHub), puis redémarre Android Studio.
2. Configure ton identité (une seule fois sur ce PC) :

```
git config --global user.name "Ton Nom"
git config --global user.email "ton-email@exemple.com"
```

L'e-mail que tu mets ici apparaît dans chaque commit publié. Si tu ne veux pas exposer ton vrai e-mail, GitHub te fournit une adresse « no-reply » : *Settings → Emails → Keep my email addresses private*, puis utilise l'adresse qu'il affiche (du type `123456+pseudo@users.noreply.github.com`).

---

## 3. Créer le dépôt sur GitHub

1. Connecte-toi sur github.com, puis **New repository** (le bouton « + » en haut à droite).
2. Nom : `MusicPlayer` (ou `android-music-player`).
3. Description courte, par exemple : *Lecteur de musique Android natif (Kotlin, Compose, Media3, Room), offline-first*.
4. Choisis **Public** ou **Private** (tu pourras changer plus tard).
5. **Ne coche aucune des cases** « Add a README », « .gitignore » et « license » : tu as déjà ces fichiers en local, et les créer des deux côtés provoque un conflit au premier envoi.
6. **Create repository**. GitHub affiche l'adresse du dépôt, du type `https://github.com/<ton-pseudo>/MusicPlayer.git`.

---

## 4. Envoyer le projet

Dans le terminal d'Android Studio, à la racine du projet :

```
git init
git add .
git status
```

Lis le résultat de `git status` avant d'aller plus loin : on doit y voir `app/`, `gradle/`, `build.gradle.kts`, etc., mais **pas** `local.properties`, ni `build/`, ni `.idea/`. Si l'un d'eux apparaît, corrige le `.gitignore` puis refais `git rm -r --cached .` et `git add .`.

Ensuite :

```
git commit -m "Initial commit : lecteur de musique Android (Media3, Room, Compose)"
git branch -M main
git remote add origin https://github.com/<ton-pseudo>/MusicPlayer.git
git push -u origin main
```

**Connexion** : GitHub n'accepte plus le mot de passe de ton compte en ligne de commande. Au premier `git push`, une fenêtre du navigateur s'ouvre (Git Credential Manager) : connecte-toi et autorise. Si elle ne s'ouvre pas, crée un *Personal Access Token* (GitHub → *Settings → Developer settings → Personal access tokens*, droit « repo ») et utilise-le à la place du mot de passe.

Alternative sans terminal : *Settings → Version Control → GitHub* dans Android Studio pour te connecter, puis menu **Git → GitHub → Share Project on GitHub**.

Recharge la page du dépôt sur GitHub : tes fichiers y sont.

---

## 5. Ajouter un README

Crée un fichier `README.md` à la racine du projet avec le contenu ci-dessous, puis adapte-le (remplace le pseudo, ajoute des captures d'écran).

````markdown
# MusicPlayer

Lecteur de musique Android **natif**, pensé offline-first : il fonctionne sans internet, et le réseau n'est qu'un bonus.

## Fonctionnalités

- Scan de la musique du téléphone (MediaStore) avec mise à jour automatique
- Lecture en arrière-plan avec notification de contrôle, écran verrouillé et Bluetooth (Media3)
- Écran de lecture : barre de progression, lecture aléatoire, répétition
- Favoris et playlists (créer, ajouter, retirer, supprimer)
- File d'attente sauvegardée : reprise là où tu t'étais arrêté
- Pochettes d'albums et couleurs dynamiques tirées de la pochette

## Captures d'écran

| Bibliothèque | Écran de lecture | Playlists |
|---|---|---|
| ![](docs/screenshots/library.png) | ![](docs/screenshots/now-playing.png) | ![](docs/screenshots/playlists.png) |

## Stack technique

| Domaine | Technologie |
|---|---|
| Langage | Kotlin |
| Interface | Jetpack Compose, Material 3 |
| Lecture audio | Media3 (ExoPlayer, MediaSession, MediaLibraryService) |
| Base de données | Room (SQLite) |
| Couleurs | AndroidX Palette |
| Architecture | MVVM, repositories, Room comme source de vérité |

## Architecture

```
UI (Compose)  ←  ViewModel (StateFlow)  ←  Repository  ←  Room / MediaStore
                       │
                       ▼
               PlayerConnection (MediaController)  ⇄  MusicService (ExoPlayer + MediaSession)
```

L'interface ne parle jamais directement au lecteur : elle passe par un `MediaController` connecté au service, ce qui permet à la musique de continuer quand l'écran est éteint.

## Compiler le projet

Prérequis : Android Studio (version récente), JDK 17 (fourni avec Android Studio), un téléphone Android 8.0+ (API 26) ou un émulateur.

```bash
git clone https://github.com/<ton-pseudo>/MusicPlayer.git
```

Ouvre le dossier dans Android Studio, laisse Gradle se synchroniser, puis lance l'app (bouton Run). Aucune clé d'API n'est nécessaire.

## Feuille de route

- [x] Liste des morceaux, lecture, mini-player
- [x] Écran de lecture (seek, shuffle, repeat)
- [x] Favoris, playlists, file persistée
- [x] Pochettes et design
- [ ] File d'attente illimitée (aujourd'hui limitée à 500 titres)
- [ ] Paroles synchronisées (.lrc local puis en ligne)
- [ ] Égaliseur, minuteur de sommeil
- [ ] Recherche instantanée
- [ ] Android Auto
- [ ] Backend de synchronisation des playlists

## Licence

Voir le fichier [LICENSE](LICENSE).
````

Les images vont dans un dossier `docs/screenshots/` : prends des captures sur ton téléphone, copie-les sur le PC, renomme-les comme dans le tableau, puis commit.

---

## 6. Choisir une licence

Sans fichier `LICENSE`, personne n'a légalement le droit de réutiliser ton code. Les choix courants :

| Licence | Ce qu'elle permet |
|---|---|
| **MIT** | Très permissive : réutilisation libre, y compris dans des projets fermés, en gardant ta mention de copyright |
| **Apache 2.0** | Comme MIT, avec en plus une clause de brevets |
| **GPL v3** | Quiconque réutilise ton code doit publier son projet sous la même licence |
| *Aucune* | Tous droits réservés : le code est visible mais pas réutilisable |

Pour ajouter la licence : sur la page du dépôt, **Add file → Create new file**, nomme-le `LICENSE`, et GitHub propose un bouton « Choose a license template ». Puis dans le terminal : `git pull`.

Si ton projet utilise un jour des bibliothèques sous GPL ou des paroles de chansons, vérifie leurs conditions avant de publier.

---

## 7. Travailler au quotidien

Un rythme simple, adapté à ton projet par jalons :

```
git status                      # voir ce qui a changé
git add .
git commit -m "Jalon 5 : pochettes et design"
git push
```

Quelques habitudes utiles :
- **Un commit par fonctionnalité qui marche**, avec un message qui dit ce qui a changé (« Ajout des favoris », « Correction du crash au démarrage »).
- **Ne commit pas du code qui ne compile pas** sur `main` : travaille sur une branche (`git switch -c feature/lyrics`) puis fusionne quand ça marche.
- **Marque tes étapes** avec des tags : `git tag v0.4 -m "Playlists et favoris"` puis `git push --tags`.
- **Rapatrier les changements** si tu travailles depuis deux PC : `git pull`.

Android Studio a aussi une interface graphique pour tout ça : menu **Git** (Commit, Push, Branches, History).

---

## 8. Compilation automatique (optionnel)

GitHub peut compiler ton projet à chaque envoi et t'avertir si ça casse. Crée le fichier `.github/workflows/build.yml` :

```yaml
name: Build

on:
  push:
    branches: [ main ]
  pull_request:

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4

      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17

      - uses: gradle/actions/setup-gradle@v4

      - name: Compiler l'application (debug)
        run: ./gradlew assembleDebug
```

Si le build échoue sur « Permission denied » pour `gradlew` (fréquent quand le dépôt vient de Windows), rends le script exécutable :

```
git update-index --chmod=+x gradlew
git commit -m "Rendre gradlew exécutable"
git push
```

Si ton projet demande un JDK plus récent que 17, change `java-version`. Tu peux regarder la valeur utilisée par Android Studio dans *Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK*.

Tu peux ensuite afficher un badge de statut dans le README :

```markdown
![Build](https://github.com/<ton-pseudo>/MusicPlayer/actions/workflows/build.yml/badge.svg)
```

---

## 9. Problèmes fréquents

| Problème | Solution |
|---|---|
| `git` n'est pas reconnu | Installe Git for Windows, puis redémarre Android Studio |
| `rejected ... fetch first` au push | Le dépôt distant contient des fichiers que tu n'as pas (README créé sur GitHub). Fais `git pull --rebase origin main`, puis `git push` |
| `Authentication failed` | Utilise la fenêtre de connexion du navigateur, ou un *Personal Access Token* à la place du mot de passe |
| `warning: LF will be replaced by CRLF` | Normal sous Windows, sans conséquence |
| `local.properties` ou `build/` apparaît dans `git status` | Ajoute-les au `.gitignore`, puis `git rm -r --cached .` et `git add .` |
| Fichier trop gros (> 100 Mo) refusé | Ne commit pas d'APK ni de fichiers audio : ajoute-les au `.gitignore` |
| **J'ai publié une clé ou un mot de passe par erreur** | Le retirer d'un nouveau commit ne suffit pas, il reste dans l'historique. Considère la clé comme compromise : révoque-la et crées-en une nouvelle |

---

## Check-list finale

- [ ] `.gitignore` vérifié, `local.properties` absent du dépôt
- [ ] Aucune clé ni mot de passe dans le code
- [ ] `README.md` avec captures d'écran
- [ ] Fichier `LICENSE` ajouté
- [ ] Premier push réussi, fichiers visibles sur GitHub
- [ ] (Optionnel) Workflow de compilation vert
