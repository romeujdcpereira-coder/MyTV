# MyTV pour TV LG (webOS)

Même appli que la version Android, écrite pour les TV LG. Aucune chaîne n'est fournie.

- **Installer** : active le mode développeur sur la TV, puis installe le fichier `.ipk` de l'onglet *Releases* avec webOS Dev Manager (1.99.20 ou plus récent).
- **Mises à jour** : automatiques. Chaque modification de `webos/` publie le nouveau code sur la branche `webos-live` ; la TV le télécharge et l'applique quand elle est au repos sur l'accueil.
- **`SHELL` dans `app/version.js`** : à augmenter seulement si `index.html`, `boot.js`, `hls.min.js` ou les polices changent. Il faut alors réinstaller le `.ipk`.
- **Version perso** : fabriquée avec la liste des secrets GitHub, publiée uniquement dans le dépôt privé.

- **Convertisseur du son** (`service/`) : la TV ne lit pas le son DTS ou TrueHD des films. Un petit service installé avec l'appli le convertit en Dolby Digital avec un ffmpeg minimal fabriqué par GitHub (`tools/build-ffmpeg.sh`, versions 32 et 64 bits, 3,5 Mo chacune).

Composants libres : hls.js (Apache 2.0), polices Roboto et Noto (SIL OFL 1.1), ffmpeg (LGPL, fabriqué au minimum par `tools/build-ffmpeg.sh`).
