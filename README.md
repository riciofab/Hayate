# Hayate 疾風

Utilitaire Android TV ultra-léger (~30 Ko, zéro dépendance) pour libérer rapidement la mémoire RAM occupée par les applications en arrière-plan.

## Fonctionnalités
- **Nettoyage instantané en 1 clic** : un clic sur la tuile depuis le launcher ferme les applications en arrière-plan sans ouvrir de fenêtre, puis affiche la RAM libérée et le nombre d'applications réellement fermées.
- **Accès rapide aux réglages** : re-cliquer sur la tuile dans les **3 secondes** suivant un nettoyage ouvre l'interface complète.
- **Jauges en direct** : RAM disponible/utilisée et espace de stockage interne libre.
- **Applications protégées** : liste blanche configurable pour exclure vos applications importantes (launcher, lecteur audio, etc.) du nettoyage.
- **Mises à jour intégrées** : l'écran de réglages propose la dernière version publiée sur GitHub et l'installe en un clic.
- **Respectueux de la vie privée** : aucune publicité, aucun traceur.

## Prérequis : débogage réseau activé

Depuis les correctifs de sécurité Android récents, une application normale n'a plus le droit de fermer les processus des autres applications. Hayate passe donc par le service ADB de la TV elle-même (`127.0.0.1:5555`), qui a ce droit.

1. Sur la TV : **Paramètres → Système → À propos**, cliquez 7 fois sur **Build** pour activer les options pour les développeurs.
2. Dans **Options pour les développeurs**, activez le **débogage USB** / **débogage réseau** (le nom varie selon le fabricant).
3. Au premier nettoyage, la TV affiche **« Autoriser le débogage ? »** : cochez **« Toujours autoriser »** puis validez. La question n'est posée qu'une fois.

Si le débogage réseau est désactivé, Hayate affiche « ADB local injoignable » et ne nettoie rien.

Seules les applications en arrière-plan sont fermées : l'application au premier plan et les services actifs ne sont pas touchés.

## Installation

Téléchargez l'APK de la [dernière release](https://github.com/riciofab/Hayate/releases/latest), puis installez-le via ADB :

```powershell
adb connect <ip-de-la-tv>:5555
adb install -r Hayate-<version>.apk
```

## Mises à jour

À chaque ouverture de l'écran de réglages, Hayate interroge la dernière release GitHub de ce dépôt. Si elle est plus récente que la version installée, un bouton **« Mettre à jour vers la vX.Y.Z »** apparaît : il télécharge l'APK et l'installe via l'ADB local, sans passer par les « sources inconnues ». L'application se ferme à la fin de l'installation ; les réglages sont conservés.

Rien n'est installé automatiquement : la mise à jour ne se lance que sur clic.

## Connexions réseau

- `127.0.0.1:5555` : l'ADB local de la TV, pour le nettoyage et l'installation des mises à jour.
- `api.github.com` et `github.com` : uniquement à l'ouverture de l'écran de réglages (recherche de mise à jour) et lors du téléchargement d'une mise à jour. Le nettoyage rapide depuis la tuile ne contacte aucun serveur.

## Compilation

```powershell
.\gradlew.bat assembleRelease
```

L'APK est généré dans `app\build\outputs\apk\release\app-release.apk`.

## Publier une nouvelle version

1. Augmentez `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. Compilez, puis créez la release avec un tag `v<versionName>` et l'APK en pièce jointe :

```powershell
.\gradlew.bat assembleRelease
Copy-Item app\build\outputs\apk\release\app-release.apk Hayate-1.2.0.apk
gh release create v1.2.0 Hayate-1.2.0.apk --title "Hayate 1.2.0" --notes "Nouveautés…"
```

Le tag doit correspondre au `versionName` (c'est lui que l'application compare) et la release doit contenir un fichier `.apk`.

**Signature** : Android n'accepte une mise à jour que si elle est signée avec la même clé que la version installée. Les releases sont signées avec la clé de débogage de la machine de compilation (`~/.android/debug.keystore`) : conservez ce fichier, sinon il faudra désinstaller l'application avant d'installer les versions suivantes.
