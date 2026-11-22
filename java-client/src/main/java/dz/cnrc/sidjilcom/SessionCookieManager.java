package dz.cnrc.sidjilcom;

import java.io.IOException;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * SessionCookieManager - Gestionnaire de cookies robuste et dédié pour Sidjilcom (Liferay).
 * 
 * Résout les problèmes fréquents liés aux cookies et aux redirections HTTP 302 :
 * 1. Capture systématique de tous les en-têtes 'Set-Cookie' (y compris sur les réponses 302/301).
 * 2. Maintien d'un dictionnaire synchronisé (JSESSIONID, cookiesession1, SID, COOKIE_SUPPORT...).
 * 3. Injection explicite de l'en-tête 'Cookie: ...' sur chaque requête HTTP sortante pour
 *    contourner les restrictions de domaine ou de chemin d'accès strictes d'InMemoryCookieStore.
 * 4. Fournit des outils d'inspection et de copie de la chaîne de cookies pour les diagnostics.
 */
public class SessionCookieManager extends CookieHandler {

    private final CookieManager standardCookieManager;
    private final Map<String, String> cookieJar = new ConcurrentHashMap<>();

    public SessionCookieManager() {
        this.standardCookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        // Initialisation avec les cookies fondamentaux requis par le portail Liferay Sidjilcom
        this.cookieJar.put("COOKIE_SUPPORT", "true");
        this.cookieJar.put("GUEST_LANGUAGE_ID", "fr_FR");
    }

    public CookieManager getStandardCookieManager() {
        return standardCookieManager;
    }

    /**
     * Définit ou remplace un cookie manuellement.
     */
    public synchronized void setCookie(String name, String value) {
        if (name != null && !name.trim().isEmpty() && value != null) {
            cookieJar.put(name.trim(), value.trim());
        }
    }

    /**
     * Parse et importe une chaîne de cookies brute (ex: issue d'une requête, d'un en-tête ou de DevTools).
     * Format supporté : 'nom1=val1; nom2=val2' ou 'Cookie: nom1=val1; ...' ou lignes multiples.
     */
    public synchronized int ingestCookieHeader(String rawCookieHeader) {
        if (rawCookieHeader == null || rawCookieHeader.trim().isEmpty()) {
            return 0;
        }

        String cleaned = rawCookieHeader.trim();
        if (cleaned.toLowerCase().startsWith("cookie:")) {
            cleaned = cleaned.substring(7).trim();
        }

        int count = 0;
        // Découper par point-virgule ou retour à la ligne
        String[] parts = cleaned.split("[;\r\n]+");
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;

            int eqIndex = trimmed.indexOf('=');
            if (eqIndex > 0) {
                String name = trimmed.substring(0, eqIndex).trim();
                String val = trimmed.substring(eqIndex + 1).trim();
                // Retirer d'éventuels guillemets englobants
                if (val.startsWith("\"") && val.endsWith("\"") && val.length() >= 2) {
                    val = val.substring(1, val.length() - 1);
                }
                if (!name.isEmpty()) {
                    cookieJar.put(name, val);
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Analyse et enregistre tous les en-têtes Set-Cookie reçus d'une réponse HTTP.
     */
    public synchronized void ingestCookiesFromResponse(HttpResponse<?> response) {
        if (response == null) return;
        List<String> setCookies = response.headers().allValues("set-cookie");
        ingestSetCookieHeaders(setCookies);
    }

    /**
     * Parse une liste d'en-têtes bruts 'Set-Cookie'.
     */
    public synchronized void ingestSetCookieHeaders(List<String> setCookieHeaders) {
        if (setCookieHeaders == null || setCookieHeaders.isEmpty()) return;

        for (String rawHeader : setCookieHeaders) {
            if (rawHeader == null || rawHeader.trim().isEmpty()) continue;

            // Découpage au premier point-virgule (nom=valeur; Path=/; HttpOnly...)
            String[] tokens = rawHeader.split(";");
            if (tokens.length > 0) {
                String firstPair = tokens[0].trim();
                int eqIdx = firstPair.indexOf('=');
                if (eqIdx > 0) {
                    String name = firstPair.substring(0, eqIdx).trim();
                    String value = firstPair.substring(eqIdx + 1).trim();
                    if (!name.isEmpty()) {
                        cookieJar.put(name, value);
                    }
                }
            }

            // Mettre également à jour le standardCookieManager sous-jacent
            try {
                URI defaultUri = URI.create("https://sidjilcom.cnrc.dz/");
                Map<String, List<String>> headers = Collections.singletonMap("Set-Cookie", Collections.singletonList(rawHeader));
                standardCookieManager.put(defaultUri, headers);
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * Génère la chaîne d'en-tête 'Cookie' au format HTTP standard (nom1=val1; nom2=val2; ...).
     */
    public synchronized String getCookieHeaderString() {
        return cookieJar.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("; "));
    }

    /**
     * Injecte explicitement l'en-tête 'Cookie' dans un HttpRequest.Builder en remplaçant tout doublon.
     */
    public synchronized void applyToRequest(HttpRequest.Builder builder) {
        String cookieStr = getCookieHeaderString();
        if (cookieStr != null && !cookieStr.isEmpty()) {
            builder.setHeader("Cookie", cookieStr);
        }
    }

    /**
     * Retourne une copie de la carte des cookies actifs.
     */
    public synchronized Map<String, String> getAllCookies() {
        return new LinkedHashMap<>(cookieJar);
    }

    /**
     * Vérifie la présence d'un cookie.
     */
    public synchronized boolean hasCookie(String name) {
        return cookieJar.containsKey(name);
    }

    /**
     * Récupère la valeur d'un cookie par son nom.
     */
    public synchronized String getCookieValue(String name) {
        return cookieJar.get(name);
    }

    /**
     * Vide tous les cookies (déconnexion ou réinitialisation).
     */
    public synchronized void clear() {
        cookieJar.clear();
        try {
            standardCookieManager.getCookieStore().removeAll();
        } catch (Exception ignored) {
        }
    }

    /**
     * Retourne un résumé technique détaillé des cookies pour la console et l'inspecteur.
     */
    public synchronized String getDetailedCookieReport() {
        if (cookieJar.isEmpty()) {
            return "Aucun cookie de session actif.";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Total cookies actifs : ").append(cookieJar.size()).append("\n");
        sb.append("------------------------------------------------------------\n");

        for (Map.Entry<String, String> entry : cookieJar.entrySet()) {
            String name = entry.getKey();
            String val = entry.getValue();
            String desc = describeCookie(name);
            sb.append(" • ").append(name).append(" = ").append(val).append("\n");
            sb.append("   └ Rôle : ").append(desc).append("\n");
        }

        return sb.toString();
    }

    private String describeCookie(String name) {
        switch (name.toUpperCase()) {
            case "JSESSIONID":
                return "Session d'application Liferay / conteneur Tomcat (Crucial pour l'authentification)";
            case "COOKIESESSION1":
                return "Cookie de persistance de session WAF / Répartiteur de charge CNRC";
            case "SID":
                return "Identifiant unique de session de navigation portail Sidjilcom";
            case "COOKIE_SUPPORT":
                return "Indicateur de compatibilité des cookies côté client (valeur: true)";
            case "GUEST_LANGUAGE_ID":
                return "Langue de l'interface (ex: fr_FR)";
            case "USER_UUID":
                return "Jeton d'identification de l'utilisateur authentifié";
            default:
                return "Cookie de session web Liferay";
        }
    }

    // --- Délégation CookieHandler standard ---

    @Override
    public Map<String, List<String>> get(URI uri, Map<String, List<String>> requestHeaders) throws IOException {
        Map<String, List<String>> result = new LinkedHashMap<>();
        String cookieStr = getCookieHeaderString();
        if (cookieStr != null && !cookieStr.isEmpty()) {
            result.put("Cookie", Collections.singletonList(cookieStr));
        }
        return result;
    }

    @Override
    public void put(URI uri, Map<String, List<String>> responseHeaders) throws IOException {
        if (responseHeaders != null) {
            for (Map.Entry<String, List<String>> entry : responseHeaders.entrySet()) {
                if ("Set-Cookie".equalsIgnoreCase(entry.getKey()) || "Set-Cookie2".equalsIgnoreCase(entry.getKey())) {
                    ingestSetCookieHeaders(entry.getValue());
                }
            }
        }
        standardCookieManager.put(uri, responseHeaders);
    }
}
