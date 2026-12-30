# Installer Market Trading Room sur votre poste

Ce guide donne la même application que celle de Nesrine : le même code, les mêmes données de marché, les mêmes comptes.
Il est écrit pour **Windows**. Comptez surtout le temps des téléchargements ; l'installation elle-même tient en une commande.

## 1. Avant de commencer

**Accès.** Le dépôt est privé. Nesrine vous invite dans GitHub (Settings → Collaborators), puis vous acceptez l'invitation reçue par e-mail.

**Outils.** Installez-les, puis **rouvrez PowerShell** pour qu'il les trouve.

| Outil | Version | Où | À savoir |
| --- | --- | --- | --- |
| Git | récente | <https://git-scm.com/download/win> | options par défaut |
| Java (JDK) | **25** | <https://adoptium.net/temurin/releases/?version=25> | cochez « Set JAVA_HOME » et « Add to PATH » |
| Node.js | **24.15 ou plus** | <https://nodejs.org> | version 24 LTS |
| PostgreSQL | **17** | <https://www.postgresql.org/download/windows/> | notez le mot de passe choisi et le **port** (5432 par défaut) |

Maven n'est pas à installer. Pour vérifier :

```powershell
git --version
java -version
node -v
```

## 2. Récupérer le projet

```powershell
git clone https://github.com/nesrine-amri/PI-final-Version- PIF
cd PIF
```

Choisissez un dossier **hors de OneDrive**, au chemin court (par exemple `C:\Projets`). Les vidéos pèsent environ 350 Mo.

## 3. Installer

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\installer.ps1
```

Si PostgreSQL n'est pas sur le port 5432, ajoutez-le, par exemple `-Port 5433`. Le script demande le mot de passe PostgreSQL
(rien ne s'affiche pendant la saisie, c'est normal), puis :

1. vérifie les outils ;
2. crée la base `pif` et y charge `database/pif.dump` : 1 011 632 cours, les trois marchés, le compte de démonstration et ses portefeuilles ;
3. écrit `backend/.env` avec des secrets tirés au hasard sur votre poste ;
4. installe les paquets du front.

Une base `pif` déjà remplie n'est jamais modifiée. Si vous en avez une ancienne à garder, installez à côté avec `-Database pif_final`.

## 4. Lancer

Il faut **deux terminaux**, ouverts dans le dossier `PIF`, à laisser ouverts.

Terminal 1, le serveur :

```powershell
npm run dev:api
```

Le premier lancement télécharge les bibliothèques. Le serveur est prêt quand <http://localhost:3002/api/health> affiche `"status":"ok"`.

Terminal 2, l'interface :

```powershell
npm run dev:web
```

Ouvrez ensuite **<http://localhost:4201>**.

**Connexion.** Adresse : `test@gmail.com`. Le mot de passe est la constante `PASSWORD` du fichier
`backend/src/main/java/com/pif/api/auth/DemoAccountInitializer.java`. C'est un compte de démonstration, sans données réelles.

Pour arrêter : `Ctrl + C` dans chaque terminal.

## 5. Les options

L'application marche sans elles. Chacune s'ajoute dans `backend/.env` ; relancez ensuite le serveur (terminal 1).

| Fonction | Sans rien faire | Pour l'avoir comme chez Nesrine |
| --- | --- | --- |
| Actualités françaises | marche | rien à faire |
| Actualités américaines | absentes | clés gratuites [Finnhub](https://finnhub.io) et [Marketaux](https://www.marketaux.com) : `NEWS_FINNHUB_KEY`, `NEWS_MARKETAUX_KEY` |
| Traduction de leurs titres | titres en anglais | [Ollama](https://ollama.com), puis `ollama pull llama3.1:8b` (4,9 Go) |
| Salle Direct (New York en temps réel) | sans cours en direct | compte gratuit [Alpaca](https://alpaca.markets) « paper » : `ALPACA_API_KEY_ID`, `ALPACA_API_SECRET_KEY` |
| Voix de Finboursa | voix du navigateur | voir ci-dessous |

Prenez chacun **vos propres clés** : les offres gratuites ont une limite par jour, qu'une clé partagée épuiserait. N'envoyez jamais
de clé par le dépôt ni dans une conversation de groupe.

**La voix de Finboursa** demande Python 3.10, plusieurs Go d'espace et, de préférence, une carte graphique NVIDIA. Dans un troisième terminal :

```powershell
npm run dev:voix
```

Le premier lancement installe tout et dure longtemps. Le modèle XTTS-v2 est réservé à un usage non commercial (licence Coqui).

## 6. Ce qui diffère de l'original

- **Retiré de la base partagée** : les autres utilisateurs, les sessions, le journal de sécurité, les conversations avec Finboursa.
- **Chaque base est indépendante** : un ordre passé chez vous n'apparaît pas chez les autres.
- **Clés de la banque** : `database/cles-demo.env` contient des clés de démonstration, nécessaires pour vérifier le relevé partagé. Ne les employez pas pour une vraie mise en service.
- **Non versé** : les pistes audio de travail des vidéos (1,5 Go). Les vidéos finies sont là.
- **Ancien front** : toujours présent, avec `npm run dev:web:ancien`, sur <http://localhost:4200>.

## 7. En cas de problème

| Ce que vous voyez | Que faire |
| --- | --- |
| « Connexion refusée sur le port 5432 » | mauvais mot de passe, ou autre port : ajoutez `-Port 5433` |
| « PostgreSQL 17 introuvable » | installé ailleurs : ajoutez `-PgRoot "D:\chemin\PostgreSQL\17"` |
| « Il faut Java 25 » alors qu'il est installé | un autre Java passe avant : corrigez `JAVA_HOME` et `PATH`, puis rouvrez PowerShell |
| « Le serveur ne répond pas » sur la page | le terminal 1 n'est pas prêt ou s'est arrêté : lisez ses dernières lignes |
| « Port 3002 (ou 4201) already in use » | une autre fenêtre fait déjà tourner l'application : fermez-la |
| « Inlining of fonts failed » | pas d'Internet au lancement : reconnectez-vous et relancez |
| Le chargement de la base s'est interrompu | supprimez la base `pif` dans pgAdmin, puis relancez l'installateur |

**Repartir de zéro** (efface vos essais sur votre poste) : supprimez la base `pif` dans pgAdmin, puis relancez l'installateur. Votre `backend/.env` est conservé.

**Récupérer une mise à jour** : `git pull`, puis `npm ci`, puis relancez les deux terminaux. Les changements de structure de la base s'appliquent seuls au démarrage.
