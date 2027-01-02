# Contrôle avant publication de FrankenStream

Chaque envoi sur `stable-1.0.0-fr` lance `publier-666.yml`, qui passe d'abord par `controle-666.yml`. Sans son accord, rien n'est construit ni publié. Aucune option ne permet de forcer.

La publication est bloquée si :
- un test échoue et n'est pas, mot pour mot, un défaut de `defauts-connus.json` ;
- un défaut déjà réparé revient, ou un défaut connu change de forme ;
- un test de `tests-attendus.txt` a disparu ou a été désactivé ;
- les tests n'ont pas pu tourner, ou leurs résultats sont incomplets ;
- le code est celui d'une version plus ancienne que la 2.0.185 ;
- on relance le même envoi après un refus des tests ;
- le code est déjà publié, ne suit pas la dernière version publiée (envoi forcé, ancien code) ou n'est pas au bout de la stable ;
- l'ancien fichier `release-666tv.yml` est revenu.

Modifier `defauts-connus.json` ou retirer une ligne de `tests-attendus.txt` demande l'accord de David.

## Essai, puis officiel

1. Un envoi accepté sur la stable passe le contrôle, puis l'appli est construite et signée **une seule fois**.
2. `paquet-666.yml` prend ces fichiers exacts : même clé que la version installée, numéro au-dessus, rien ne manque. Puis il les installe par-dessus la dernière version officielle, sur deux Android 11 simulés (bas : 64 bits, haut : 32 bits).
3. Ils sont mis en ligne comme **essai** (« prerelease »), relus et comparés octet par octet. Les Shield réglées sur le canal stable ne le proposent pas. Une Shield qui l'a ne l'envoie pas à l'autre.
4. David accepte : l'essai devient officiel (`gh release edit vX --prerelease=false --latest`). Rien n'est reconstruit. Les deux Shield le reçoivent alors ensemble.
5. David refuse : l'essai reste un essai, ou est retiré. Le prochain envoi prend le numéro suivant.

## Retour arrière

`python3 securite/preparer_retour.py 2.0.186` (ou `2.0.185`) prépare une branche sur l'ordinateur. Il n'envoie et ne publie rien.
- Le code est exactement celui de l'ancienne version ; seuls la publication et ses contrôles restent ceux d'aujourd'hui.
- Android refuse de revenir à un numéro plus petit : l'ancien code repart donc sous le numéro suivant, comme une mise à jour. Il ne faut jamais désinstaller Frank.
- Les tests de cette ancienne version passent tous. Ses défauts d'époque sont nommés dans `retours/<version>/defauts-connus.json`.
- Publier ce retour demande l'accord de David, comme toute version.

## Réglages GitHub à faire une fois, avec l'accord de David

1. Ces réglages se font juste avant le premier envoi de `publier-666.yml` sur la stable.
2. Éteindre `release-666tv.yml` (Actions → Publier 666TV → Disable workflow), et aussi `android-release.yml` et `build-full-release.yml`. Un fichier éteint ne peut plus être lancé depuis aucune branche, même ancienne.
3. Protéger `stable-1.0.0-fr` : pas d'envoi forcé, pas de suppression.
