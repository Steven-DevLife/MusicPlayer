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