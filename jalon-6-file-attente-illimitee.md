# Jalon 6 : supprimer la limite des 500 titres

Résultat attendu : quand tu touches un morceau, **toute la liste affichée** (bibliothèque entière, favoris ou playlist) devient la file d'attente. Suivant, précédent et lecture aléatoire fonctionnent sur tous les titres, et la file sauvegardée au jalon 4 contient aussi tous les titres.

## Pourquoi il y avait une limite, et comment on la lève

Jusqu'ici, l'interface construisait un `MediaItem` complet par morceau (URI, titre, artiste, pochette...) et envoyait la liste au service. Ces objets traversent la frontière entre l'app et le service, et envoyer des milliers d'objets lourds d'un coup est lent et fragile : c'est pour ça qu'on se limitait à une fenêtre de 500.

La nouvelle approche :

```
Avant :  UI ──[ 500 MediaItem complets ]──▶ Service ──▶ ExoPlayer

Après :  UI ──[ N identifiants seulement ]──▶ Service
                                                │  retrouve les morceaux dans Room
                                                ▼
                                            ExoPlayer (file complète)
```

L'interface n'envoie plus que des identifiants (un `MediaItem` minimal avec juste le `mediaId`). Le service, qui a accès à la base Room, les transforme en vrais morceaux dans `onAddMediaItems`, un point d'entrée prévu par Media3 pour ça. Ça marche aussi pour les commandes qui viennent d'ailleurs (Bluetooth, Assistant Google, Android Auto plus tard).

Fichiers concernés (6 petites modifications, aucun nouveau fichier) :

| Fichier | Modification |
|---|---|
| `data/local/SongDao.kt` | 1 requête |
| `data/repository/SongRepository.kt` | 1 fonction |
| `player/MusicService.kt` | 4 modifications |
| `player/PlayerConnection.kt` | 3 modifications |
| `ui/library/LibraryViewModel.kt` | remplacer `playFrom` |
| `ui/nowplaying/NowPlayingScreen.kt` | compteur « 3 / 1243 » (utile pour vérifier) |

Pas de nouvelle dépendance, pas de changement de base de données : **pas besoin de désinstaller** l'app.

---

## 1. `data/local/SongDao.kt`

Ajoute cette requête dans l'interface `SongDao` :

```kotlin
    @Query("SELECT * FROM songs WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<SongEntity>
```

## 2. `data/repository/SongRepository.kt`

Ajoute cette fonction dans la classe `SongRepository` :

```kotlin
    /**
     * Retrouve des morceaux à partir de leurs identifiants.
     * Par paquets de 500 : SQLite limite le nombre de valeurs dans un « IN (...) ».
     */
    suspend fun getByIds(ids: Collection<Long>): Map<Long, SongEntity> =
        withContext(Dispatchers.IO) {
            ids.distinct()
                .chunked(500)
                .flatMap { dao.getByIds(it) }
                .associateBy { it.id }
        }
```

(`withContext`, `Dispatchers` et `SongEntity` sont déjà importés dans ce fichier depuis le jalon 1.)

## 3. `player/MusicService.kt` : 4 modifications

**a)** Ajoute ces imports en haut du fichier :

```kotlin
import android.content.ContentUris
import android.provider.MediaStore
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.future
```

**b)** Ajoute le repository, à côté de `private val queueStore by lazy { ... }` :

```kotlin
    private val songRepository by lazy { (application as MusicApp).songRepository }
```

**c)** Dans `onCreate()`, remplace `object : MediaLibrarySession.Callback {}` par `LibraryCallback()` :

```kotlin
        mediaSession = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(openAppIntent)
            .setBitmapLoader(ArtworkBitmapLoader(this))
            .build()
```

(Si tu avais supprimé `.setBitmapLoader(...)` au jalon 5, garde ta version sans cette ligne.)

**d)** Ajoute cette classe dans `MusicService`, juste avant le `private companion object` :

```kotlin
    /**
     * Les contrôleurs (notre écran, Bluetooth, Assistant...) n'envoient que des identifiants.
     * C'est ici qu'on les transforme en vrais morceaux jouables.
     */
    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> = mainScope.future {

            // Une seule passe sur Room pour toute la file (par paquets de 500)
            val songs = songRepository.getByIds(mediaItems.mapNotNull { it.mediaId.toLongOrNull() })

            // Le résultat doit garder le même ordre et la même taille que la demande
            mediaItems.map { item ->
                val id = item.mediaId.toLongOrNull()
                val resolved = id?.let { songs[it] }?.toMediaItem()
                when {
                    resolved != null -> resolved
                    item.localConfiguration != null -> item          // déjà jouable tel quel
                    id != null -> item.buildUpon()                   // absent de Room : on tente le fichier
                        .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id))
                        .build()
                    else -> item
                }
            }.toMutableList()
        }
    }
```

La dépendance `kotlinx-coroutines-guava` (qui fournit `future`) a été ajoutée à l'étape 4 du démarrage du projet. Si l'import reste en rouge, vérifie la ligne `implementation(libs.kotlinx.coroutines.guava)` dans `app/build.gradle.kts` et refais un Sync.

## 4. `player/PlayerConnection.kt` : 3 modifications

**a)** Remplace la fonction `playQueue` par celle-ci (elle reçoit maintenant des identifiants) :

```kotlin
    /** Lance la lecture de la file [songIds] à partir de [startIndex]. Le service retrouve les morceaux. */
    fun playQueue(songIds: List<Long>, startIndex: Int) {
        val c = controller ?: return
        val items = songIds.map { id ->
            MediaItem.Builder().setMediaId(id.toString()).build()
        }
        c.setMediaItems(items, startIndex, C.TIME_UNSET)
        c.prepare()
        c.play()
    }
```

**b)** Dans `data class PlayerUiState`, ajoute deux champs :

```kotlin
    val queueSize: Int = 0,
    val queueIndex: Int = 0,
```

**c)** Dans `private fun publish(player: Player)`, ajoute les deux lignes correspondantes dans la construction de `PlayerUiState(...)` :

```kotlin
            queueSize = player.mediaItemCount,
            queueIndex = player.currentMediaItemIndex,
```

## 5. `ui/library/LibraryViewModel.kt`

Remplace la fonction `playFrom` (avec son commentaire sur la fenêtre de 500) par :

```kotlin
    /** Lance la lecture de [list] à partir de [index] : toute la liste devient la file d'attente. */
    fun playFrom(list: List<SongEntity>, index: Int) {
        if (index !in list.indices) return
        player.playQueue(list.map { it.id }, index)
    }
```

L'import `com.stevendevlife.musicplayer.player.toMediaItem` n'est plus utilisé dans ce fichier : tu peux le supprimer (sans conséquence si tu le laisses).

## 6. `ui/nowplaying/NowPlayingScreen.kt` : compteur de file

Ajoute cet import :

```kotlin
import androidx.compose.foundation.layout.width
```

Puis remplace le `Row` du haut de l'écran (celui qui contient seulement le bouton Retour) par :

```kotlin
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
                }
                Spacer(Modifier.weight(1f))
                if (state.queueSize > 0) {
                    Text(
                        text = "${state.queueIndex + 1} / ${state.queueSize}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(16.dp))
            }
```

Ce compteur affiche la position dans la file (par exemple « 3 / 1243 ») : c'est le moyen de vérifier que la file est complète. Avec la lecture aléatoire activée, il montre la position dans l'ordre d'origine de la liste.

---

## Test

1. **Run** (sans désinstaller), puis touche un morceau au **milieu** de la bibliothèque.
2. Ouvre l'écran de lecture : le compteur affiche la taille **totale** de ta liste (le nombre de morceaux de l'onglet Morceaux), et plus 500 au maximum. Compare avec le nombre de titres de ta bibliothèque.
3. Appuie plusieurs fois sur Suivant, puis sur Précédent : la navigation passe d'un titre à l'autre dans l'ordre de la liste, y compris loin du morceau de départ.
4. Active **Aléatoire** : les titres suivants viennent de toute la liste.
5. Lance un morceau depuis l'onglet **Favoris**, puis depuis une **playlist** : le compteur indique à chaque fois la taille de cette liste.
6. **File persistée** : mets en pause, ferme l'app depuis les récents, rouvre-la : le compteur affiche toujours la taille complète de la file et le même morceau.
7. Si ta bibliothèque a moins de 500 morceaux, tu ne verras pas la différence avec avant, mais le compteur doit quand même afficher le total exact de la liste.

## Si ça ne marche pas

- **Rien ne se lance au clic** : ouvre Logcat avec le filtre `package:mine level:error`. Une exception dans `onAddMediaItems` y apparaîtra. Vérifie que `LibraryCallback()` est bien utilisé à l'étape 3c.
- **Le morceau démarre sans titre ni pochette** : le service n'a pas retrouvé le morceau dans Room. Vérifie la requête `getByIds` et que `songRepository` pointe vers `(application as MusicApp).songRepository`.
- **Le compteur affiche un nombre inférieur à ta liste** : renvoie-moi le compteur et la taille de ta liste, ça m'indiquera si la file est tronquée en route.
- **Délai avant le début de la lecture** sur une très grosse bibliothèque (plusieurs milliers de titres) sur un téléphone modeste : le service prépare toute la file d'un coup. Dis-moi la durée constatée : on pourra le rendre plus progressif, en ne résolvant d'abord que les titres autour du morceau de départ.
- **Erreur de compilation** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté.

## Après le test

Pense à cocher la ligne « File d'attente illimitée » dans la feuille de route du `README.md`, puis à faire un commit et un tag :

```
git add .
git commit -m "Jalon 6 : file d'attente illimitée (le service retrouve les morceaux dans Room)"
git tag v0.6
git push --tags
git push
```
