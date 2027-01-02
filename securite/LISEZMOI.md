# Contrôle avant publication de FrankenStream

Chaque envoi sur `stable-1.0.0-fr` passe d'abord par `controle-666.yml`. Sans son accord, rien n'est construit ni publié. Aucune option ne permet de forcer.

La publication est bloquée si :
- un test échoue et n'est pas, mot pour mot, un défaut de `defauts-connus.json` ;
- un défaut déjà réparé revient, ou un défaut connu change de forme ;
- un test de `tests-attendus.txt` a disparu ou a été désactivé ;
- les tests n'ont pas pu tourner, ou leurs résultats sont incomplets ;
- le code est celui d'une version plus ancienne que la 2.0.185 ;
- on relance le même envoi après un refus des tests.

Modifier `defauts-connus.json` ou retirer une ligne de `tests-attendus.txt` demande l'accord de David.
