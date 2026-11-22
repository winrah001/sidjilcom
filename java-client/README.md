# Projet IntelliJ IDEA : Client Sidjilcom (CNRC) — Recherche Personne Physique & Batch Excel

Application de bureau Java AWT / Swing complète et autonome, conçue pour automatiser les interactions avec le portail officiel **Sidjilcom (CNRC)** :

```
Aller au site → Changer la langue → Aller à la page Login → Faire le Login →
Aller à la page de recherche → Sélectionner Recherche Personne Physique (recherchePP.jsp) →
Remplir le Formulaire N°2 et lancer la recherche →
Tester si le message "Erreur:il n'y a pas de résultat pour les critères sélectionnés." est affiché →
Visiter la page où se trouve le bouton Personne Physique et entamer une nouvelle recherche séquentielle.
```

---

## 🚀 Ouverture et Exécution dans IntelliJ IDEA

Ce projet contient l'intégralité des configurations natives pour **JetBrains IntelliJ IDEA** (`.idea/` et `.iml`).

### 1. Ouvrir dans IntelliJ IDEA :
1. Lancez **IntelliJ IDEA**.
2. Cliquez sur **Open** (ou **File > Open...**).
3. Sélectionnez le dossier décompressé `java-client` (ou le dossier contenant `pom.xml`).
4. IntelliJ détectera automatiquement le projet Maven et chargera les dépendances Apache POI.

### 2. Exécution :
- Dans la barre d'outils en haut à droite d'IntelliJ, la configuration **`Run Sidjilcom App`** est déjà prête.
- Cliquez simplement sur le bouton vert **Run (▶)**.
- Ou ouvrez `dz.cnrc.sidjilcom.SidjilcomApp` et faites un clic-droit > **Run 'SidjilcomApp.main()'**.

> **Note importante sur les en-têtes HTTP (Java 17+) :**
> Le projet inclut l'argument VM :
> `-Djdk.httpclient.allowRestrictedHeaders=cookie,host`
> Cela permet à l'application d'injecter manuellement l'en-tête de session `Cookie` sans être bloquée par le runtime Java standard.

---

## 📋 Les Étapes Protocolaires Implémentées

| Étape | Action | URL / Méthode |
|---|---|---|
| **1** | **Aller au site** | `GET https://sidjilcom.cnrc.dz/` (Initialisation des cookies WAF et Liferay) |
| **2** | **Changer la langue** | Mise à jour du cookie `GUEST_LANGUAGE_ID=fr_FR` (ou `ar_SA`) et requête `/c/portal/update_language` |
| **3** | **Aller à la page Login** | `GET /web/sidjilcom/login` (Extraction de `p_auth` CSRF et du timestamp `formDate`) |
| **4** | **Faire le login** | `POST` avec gestion du code 302 et persistance des cookies de session connectée |
| **5** | **Aller à la page de recherche** | `GET /group/sidjilcom/repertoire-des-commercants` (Initialisation du portlet) |
| **6** | **Sélectionner Recherche Personne Physique** | `GET ...&_mvcPath=%2FrecherchePP.jsp` (Chargement du formulaire Personne Physique) |
| **7** | **Remplir le Formulaire N°2** | Envoi de Nom (Col 1), Prénom (Col 2), Date de Naissance (Col 3) au Formulaire N°2 |
| **8** | **Tester le message d'erreur** | Vérification exacte de `"Erreur:il n'y a pas de résultat pour les critères sélectionnés."` |
| **9** | **Visiter la page Personne Physique & Réinitialiser** | Rechargement propre de `recherchePP.jsp` pour la prochaine ligne Excel |

---

## 📊 Format du Fichier Excel (.xlsx)

Le fichier Excel (.xlsx) utilisé pour le traitement par lot comporte 4 colonnes :

| Col 1 | Col 2 | Col 3 | Col 4 (Généré automatiquement) |
|---|---|---|---|
| **Nom** | **Prénom** | **Date de Naissance** | **Résultat / Alerte retournée** |
| BENALIA | MOHAMED | 12/04/1980 | *Erreur:il n'y a pas de résultat pour les critères sélectionnés.* |
| SAIDI | KARIM | 25/08/1975 | *Commerçant trouvé : RC 16/00-123456...* |

Un bouton **"Générer modèle XLSX"** dans l'application permet de créer un exemple pré-rempli en un clic.

---

## 🛠️ Architecture du Code Source

- **`dz.cnrc.sidjilcom.SidjilcomApp`** : Fenêtre principale AWT/Swing avec onglets de navigation.
- **`dz.cnrc.sidjilcom.service.SidjilcomClient`** : Moteur HTTP orchestrant les 9 étapes du protocole.
- **`dz.cnrc.sidjilcom.SessionCookieManager`** : Gestionnaire universel de cookies de session.
- **`dz.cnrc.sidjilcom.ui.XlsxBatchPanel`** : Panneau de traitement automatique du fichier Excel.
- **`dz.cnrc.sidjilcom.ui.ManualSearchPanel`** : Panneau de test unitaire pour une recherche Personne Physique.
- **`dz.cnrc.sidjilcom.ui.LoginPanel`** : Panneau de connexion, changement de langue et diagnostic.
- **`dz.cnrc.sidjilcom.model.*`** : Modèles de données (`FormInfo`, `SearchResult`).
