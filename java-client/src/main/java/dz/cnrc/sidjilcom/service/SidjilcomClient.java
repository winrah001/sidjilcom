package dz.cnrc.sidjilcom.service;

import dz.cnrc.sidjilcom.SessionCookieManager;
import dz.cnrc.sidjilcom.model.FormInfo;
import dz.cnrc.sidjilcom.model.SearchResult;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.NameValuePair;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.message.BasicNameValuePair;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Moteur client HTTP pour le portail Sidjilcom (CNRC).
 * 
 * Implémente le cycle de vie complet demandé :
 * 1. Aller au site (https://sidjilcom.cnrc.dz/)
 * 2. Changer la langue (Français fr_FR / Arabe ar_SA)
 * 3. Aller à la page login (/web/sidjilcom/login)
 * 4. Faire le login (POST sécurisé avec gestion 302 PRG et persistance cookies)
 * 5. Aller à la page de recherche (/group/sidjilcom/repertoire-des-commercants)
 * 6. Sélectionner recherche personne physique (recherchePP.jsp)
 * 7. Remplir le formulaire num 2 et entamer la recherche (Nom, Prénom, Date de Naissance)
 * 8. Tester si le message "Erreur:il n'y a pas de résultat pour les critères sélectionnés." est affiché
 * 9. Visiter la page avec le bouton personne physique et entamer une nouvelle recherche séquentielle.
 */
public class SidjilcomClient {

    public static final String SITE_ROOT_URL = "https://sidjilcom.cnrc.dz/";
    public static final String SITE_ACCUEIL_URL = "https://sidjilcom.cnrc.dz/web/sidjilcom/accueil";
    public static final String LOGIN_URL = "https://sidjilcom.cnrc.dz/web/sidjilcom/login";
    public static final String REPERTOIRE_URL = "https://sidjilcom.cnrc.dz/group/sidjilcom/repertoire-des-commercants";
    public static final String RECHERCHE_PP_URL = "https://sidjilcom.cnrc.dz/group/sidjilcom/repertoire-des-commercants?p_p_id=dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK&p_p_lifecycle=0&p_p_state=normal&p_p_mode=view&_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_mvcPath=%2FrecherchePP.jsp";

    public static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";
    private static final Pattern AUTH_TOKEN_PATTERN =
            Pattern.compile("Liferay\\.authToken\\s*=\\s*\"([^\"]+)\"");
    private final HttpClient httpClient;
    private final SessionCookieManager cookieManager;
    private String currentLanguage = "fr_FR";
    private Consumer<String> logListener = System.out::println;

    // Cache d'état de la dernière page chargée
    private String lastPAuth = null;
    private String lastFormDate = null;
    private String lastRecherchePpHtml = null;

    public SidjilcomClient() {
        this(new SessionCookieManager());
    }

    public SidjilcomClient(SessionCookieManager cookieManager) {
        this.cookieManager = cookieManager;
        System.setProperty("jdk.httpclient.allowRestrictedHeaders", "cookie,host");
        this.httpClient = HttpClient.newBuilder()
                .cookieHandler(this.cookieManager)
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NEVER) // Gestion explicite des 302 pour garantir les cookies
                .build();
    }

    public void setLogListener(Consumer<String> logListener) {
        this.logListener = logListener != null ? logListener : s -> {};
    }

    private void log(String msg) {
        if (logListener != null) {
            logListener.accept(msg);
        }
    }

    public SessionCookieManager getCookieManager() {
        return cookieManager;
    }

    public String getCurrentLanguage() {
        return currentLanguage;
    }

    // =========================================================================
    // ÉTAPE 1 : ALLER AU SITE
    // =========================================================================
    public boolean visitSite() {
        log("[1/9] Visite du site racine Sidjilcom CNRC : " + SITE_ROOT_URL);
        try {
            HttpRequest.Builder req = HttpRequest.newBuilder()
                    .uri(URI.create(SITE_ROOT_URL))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", getAcceptLanguageHeader())
                    .GET();
            cookieManager.applyToRequest(req);

            HttpResponse<String> resp = httpClient.send(req.build(), HttpResponse.BodyHandlers.ofString());
            cookieManager.ingestCookiesFromResponse(resp);
            log("  -> Réponse site reçue (HTTP " + resp.statusCode() + "). Cookies initialisés.");

            // Si redirection vers /accueil
            if (resp.statusCode() == 301 || resp.statusCode() == 302) {
                String loc = resp.headers().firstValue("Location").orElse(null);
                if (loc != null) {
                    String resolved = resolveUrl(loc);
                    log("  -> Suivi de redirection vers : " + resolved);
                    HttpRequest.Builder followReq = HttpRequest.newBuilder()
                            .uri(URI.create(resolved))
                            .header("User-Agent", USER_AGENT)
                            .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                            .header("Accept-Language", getAcceptLanguageHeader())
                            .GET();
                    cookieManager.applyToRequest(followReq);
                    HttpResponse<String> followResp = httpClient.send(followReq.build(), HttpResponse.BodyHandlers.ofString());
                    cookieManager.ingestCookiesFromResponse(followResp);
                }
            }
            return true;
        } catch (Exception ex) {
            log("Erreur lors de la visite du site: " + ex.getMessage());
            return false;
        }
    }

    // =========================================================================
    // ÉTAPE 2 : CHANGER LA LANGUE
    // =========================================================================
    public boolean changeLanguage(String langCode) {
        if (langCode == null || (!langCode.equals("fr_FR") && !langCode.equals("ar_SA"))) {
            langCode = "fr_FR";
        }
        this.currentLanguage = langCode;
        log("[2/9] Changement de langue vers : " + langCode + " (" + (langCode.equals("fr_FR") ? "Français" : "Arabe") + ")");

        // Mise à jour du cookie Liferay
        cookieManager.setCookie("GUEST_LANGUAGE_ID", langCode);

        // Appel de la commande de changement de langue Liferay
        try {
            String langUrl = "https://sidjilcom.cnrc.dz/c/portal/update_language?p_l_id=18&languageId=" + langCode;
            HttpRequest.Builder req = HttpRequest.newBuilder()
                    .uri(URI.create(langUrl))
                    .timeout(Duration.ofSeconds(10))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                    .header("Accept-Language", getAcceptLanguageHeader())
                    .GET();
            cookieManager.applyToRequest(req);

            HttpResponse<String> resp = httpClient.send(req.build(), HttpResponse.BodyHandlers.ofString());
            cookieManager.ingestCookiesFromResponse(resp);
            log("  -> Confirmation changement langue (HTTP " + resp.statusCode() + "). Cookie GUEST_LANGUAGE_ID=" + langCode);
            return true;
        } catch (Exception ex) {
            log("  -> Avertissement changement langue HTTP: " + ex.getMessage() + " (Cookie forcé à " + langCode + ")");
            return true;
        }
    }

    // =========================================================================
    // ÉTAPE 3 : ALLER À LA PAGE LOGIN & EXTRACTION DES TOKENS
    // =========================================================================
    public String goToLoginPage() {
        log("[3/9] Navigation vers la page de login : " + LOGIN_URL);
        try {
            HttpRequest.Builder req = HttpRequest.newBuilder()
                    .uri(URI.create(LOGIN_URL))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", getAcceptLanguageHeader())
                    .header("Referer", SITE_ACCUEIL_URL)
                    .GET();
            cookieManager.applyToRequest(req);

            HttpResponse<String> resp = httpClient.send(req.build(), HttpResponse.BodyHandlers.ofString());
            cookieManager.ingestCookiesFromResponse(resp);
            String html = resp.body();

            // Extraire p_auth
            this.lastPAuth = extractValue(html, "p_auth=([a-zA-Z0-9_-]+)", "name=[\"']p_auth[\"'][^>]*value=[\"']([^\"']+)[\"']");
            // Extraire formDate
            this.lastFormDate = extractValue(html, "name=[\"']_com_liferay_login_web_portlet_LoginPortlet_formDate[\"'][^>]*value=[\"']([^\"']+)[\"']", "name=[\"']formDate[\"'][^>]*value=[\"']([^\"']+)[\"']");

            log("  -> Page de login reçue (HTTP " + resp.statusCode() + ", Longueur corps: " + html.length() + " octets)");
            log("  -> Jeton CSRF p_auth : " + (lastPAuth != null ? lastPAuth : "(non trouvé)"));
            log("  -> Timestamp formDate: " + (lastFormDate != null ? lastFormDate : "(non trouvé)"));

            return html;
        } catch (Exception ex) {
            log("Erreur lors du chargement de la page de login: " + ex.getMessage());
            return null;
        }
    }

    // =========================================================================
    // ÉTAPE 4 : FAIRE LE LOGIN
    // =========================================================================
    public boolean performLogin(String username, String password, boolean rememberMe) {
        log("[4/9] Exécution de l'authentification (Login) pour l'utilisateur : " + username);

        if (lastPAuth == null) {
            goToLoginPage();
        }

        try {
            String pAuthParam = (lastPAuth != null && !lastPAuth.isEmpty()) ? "&p_auth=" + URLEncoder.encode(lastPAuth, StandardCharsets.UTF_8) : "";
            String actionUrl = "https://sidjilcom.cnrc.dz/web/sidjilcom/login?p_p_id=com_liferay_login_web_portlet_LoginPortlet&p_p_lifecycle=1&p_p_state=normal&p_p_mode=view&_com_liferay_login_web_portlet_LoginPortlet_javax.portlet.action=%2Flogin%2Flogin&_com_liferay_login_web_portlet_LoginPortlet_mvcRenderCommandName=%2Flogin%2Flogin" + pAuthParam;

            Map<String, String> params = new LinkedHashMap<>();
            if (lastFormDate != null) {
                params.put("_com_liferay_login_web_portlet_LoginPortlet_formDate", lastFormDate);
            }
            params.put("_com_liferay_login_web_portlet_LoginPortlet_saveLastPath", "false");
            params.put("_com_liferay_login_web_portlet_LoginPortlet_redirect", "/group/sidjilcom/repertoire-des-commercants");
            params.put("_com_liferay_login_web_portlet_LoginPortlet_doActionAfterLogin", "false");
            params.put("_com_liferay_login_web_portlet_LoginPortlet_login", username);
            params.put("_com_liferay_login_web_portlet_LoginPortlet_password", password);
            params.put("_com_liferay_login_web_portlet_LoginPortlet_rememberMe", rememberMe ? "true" : "false");
            params.put("_com_liferay_login_web_portlet_LoginPortlet_checkbox", rememberMe ? "true" : "false");

            String body = buildFormEncodedBody(params);

            HttpRequest.Builder postReq = HttpRequest.newBuilder()
                    .uri(URI.create(actionUrl))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", USER_AGENT)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", getAcceptLanguageHeader())
                    .header("Referer", LOGIN_URL)
                    .header("Origin", "https://sidjilcom.cnrc.dz")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            cookieManager.applyToRequest(postReq);

            HttpResponse<String> postResp = httpClient.send(postReq.build(), HttpResponse.BodyHandlers.ofString());
            cookieManager.ingestCookiesFromResponse(postResp);

            int postCode = postResp.statusCode();
            log("  -> Réponse POST Login reçue : HTTP " + postCode);

            // Suivi de la redirection 302 (Pattern PRG Liferay)
            if (postCode == 301 || postCode == 302 || postCode == 303 || postCode == 307) {
                String loc = postResp.headers().firstValue("Location").orElse(null);
                if (loc != null) {
                    String targetUrl = resolveUrl(loc);
                    log("  -> Suivi de redirection (302) vers : " + targetUrl);

                    HttpRequest.Builder redirReq = HttpRequest.newBuilder()
                            .uri(URI.create(targetUrl))
                            .header("User-Agent", USER_AGENT)
                            .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                            .header("Accept-Language", getAcceptLanguageHeader())
                            .GET();
                    cookieManager.applyToRequest(redirReq);

                    HttpResponse<String> redirResp = httpClient.send(redirReq.build(), HttpResponse.BodyHandlers.ofString());
                    cookieManager.ingestCookiesFromResponse(redirResp);
                    String redirHtml = redirResp.body();

                    // Vérifier si un message d'erreur est affiché
                    String errMsg = extractAlertOrError(redirHtml);
                    if (errMsg != null && (errMsg.toLowerCase().contains("erreur") || errMsg.toLowerCase().contains("échec") || errMsg.toLowerCase().contains("invalide"))) {
                        log("  -> ÉCHEC Connexion : " + errMsg);
                        return false;
                    }
                }
            }

            log("  -> Connexion établie avec succès ! Cookies de session enregistrés.");
            return true;
        } catch (Exception ex) {
            log("Erreur lors de l'authentification: " + ex.getMessage());
            return false;
        }
    }

    // =========================================================================
    // ÉTAPE 5 : ALLER À LA PAGE DE RECHERCHE
    // =========================================================================
    public String goToRepertoireRecherche() {
        log("[5/9] Envoi de la requête GET vers la page Recherche : " + REPERTOIRE_URL);
        try {
            String currentUrl = REPERTOIRE_URL;
            String html = "";
            int hops = 0;

            while (hops < 4) {
                hops++;
                HttpRequest.Builder req = HttpRequest.newBuilder()
                        .uri(URI.create(currentUrl))
                        .timeout(Duration.ofSeconds(15))
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", getAcceptLanguageHeader())
                        .header("Referer", LOGIN_URL)
                        .GET();
                cookieManager.applyToRequest(req);

                HttpResponse<String> resp = httpClient.send(req.build(), HttpResponse.BodyHandlers.ofString());
                cookieManager.ingestCookiesFromResponse(resp);
                html = resp.body();

                if (resp.statusCode() == 301 || resp.statusCode() == 302 || resp.statusCode() == 303) {
                    String loc = resp.headers().firstValue("Location").orElse(null);
                    if (loc != null) {
                        currentUrl = resolveUrl(loc);
                        continue;
                    }
                }
                break;
            }

            log("  -> Réponse de la requête GET Recherche reçue (Longueur corps: " + html.length() + " octets).");
            return html;
        } catch (Exception ex) {
            log("Erreur lors du chargement de la page Recherche: " + ex.getMessage());
            return "";
        }
    }

    // =========================================================================
    // ÉTAPE 6 : SÉLECTIONNER RECHERCHE PERSONNE PHYSIQUE (recherchePP.jsp)
    // =========================================================================
    public String selectRecherchePersonnePhysique() {
        log("[6/9] Sélection du mode 'Recherche Personne Physique' (recherchePP.jsp)...");
        log("  -> URL cible : " + RECHERCHE_PP_URL);

        try {
            String currentUrl = RECHERCHE_PP_URL;
            String html = "";
            int hops = 0;

            while (hops < 4) {
                hops++;
                HttpRequest.Builder req = HttpRequest.newBuilder()
                        .uri(URI.create(currentUrl))
                        .timeout(Duration.ofSeconds(15))
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", getAcceptLanguageHeader())
                        .header("Referer", REPERTOIRE_URL)
                        .GET();
                cookieManager.applyToRequest(req);

                HttpResponse<String> resp = httpClient.send(req.build(), HttpResponse.BodyHandlers.ofString());
                cookieManager.ingestCookiesFromResponse(resp);
                html = resp.body();

                if (resp.statusCode() == 301 || resp.statusCode() == 302 || resp.statusCode() == 303) {
                    String loc = resp.headers().firstValue("Location").orElse(null);
                    if (loc != null) {
                        currentUrl = resolveUrl(loc);
                        continue;
                    }
                }
                break;
            }

            this.lastRecherchePpHtml = html;
            log("  -> Page 'recherchePP.jsp' chargée avec succès (Longueur corps: " + html.length() + " octets).");
            return html;
        } catch (Exception ex) {
            log("Erreur lors de la sélection de Recherche Personne Physique: " + ex.getMessage());
            return "";
        }
    }

    // =========================================================================
    // ÉTAPE 7 : REMPLIR LE FORMULAIRE NUM 2 ET ENTAMER LA RECHERCHE
    // =========================================================================
//    public SearchResult searchPersonnePhysique(String nom, String prenom, String dateNaissance) {
//        log("[7/9] Remplissage du Formulaire N°2 (Personne Physique) & Lancement de la recherche :");
//        log("  • Nom             : " + (nom != null ? nom : ""));
//        log("  • Prénom          : " + (prenom != null ? prenom : ""));
//        log("  • Date Naissance  : " + (dateNaissance != null ? dateNaissance : ""));
//        senariozero();
//        try {
//            // S'assurer que le formulaire recherchePP.jsp est chargé
//            String formPageHtml = this.lastRecherchePpHtml;
//            if (formPageHtml == null || formPageHtml.isEmpty()) {
//                formPageHtml = selectRecherchePersonnePhysique();
//            }
//
//            // Parser les formulaires et cibler le Formulaire 2
//            List<FormInfo> forms = parseForms(formPageHtml);
//            FormInfo targetForm = null;
//            if (forms.size() >= 3) {
//                targetForm = forms.get(2); // Le 2ème formulaire selon la demande explicite
//                log("  -> Formulaire N°2 identifié avec succès (action: " + targetForm.action + ").");
//            } else if (!forms.isEmpty()) {
//                targetForm = forms.get(0);
//                log("  -> Formulaire unique trouvé (utilisé comme cible).");
//            }
//
//            Map<String, String> postParams = new LinkedHashMap<>();
//            String actionUrl = RECHERCHE_PP_URL;
//            String nom_url = "_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_nom";
//            String prenom_url = "_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_prenom";
//            String d_naiss_url = "_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_d_naiss";
//            String responseHtml = "";
//            int statusCode = 0;
//
//            String encodedNom = URLEncoder.encode(nom_url, StandardCharsets.UTF_8);
//            String encodedPreom = URLEncoder.encode(prenom_url, StandardCharsets.UTF_8);
//            String encodedD_naiss = URLEncoder.encode(d_naiss_url, StandardCharsets.UTF_8);
////            actionUrl = String.format("%s?"+encodedNom+"=%s&"+encodedPreom+"=%s&"+encodedD_naiss+"=%s", actionUrl, nom,prenom,dateNaissance);
///*            if (actionUrl != null) {
//                String redirUrl = RECHERCHE_PP_URL;
//                HttpRequest.Builder followReq = HttpRequest.newBuilder()
//                        .uri(URI.create(actionUrl))
//                        .header("User-Agent", USER_AGENT)
//                        .header("Accept", "text/html,application/xhtml+xml,*//*;q=0.8")
//                        .header("Accept-Language", getAcceptLanguageHeader())
//                        .header("Referer", actionUrl)
//                        .GET();
//                cookieManager.applyToRequest(followReq);
//                HttpResponse<String> followResp = httpClient.send(followReq.build(), HttpResponse.BodyHandlers.ofString());
//                cookieManager.ingestCookiesFromResponse(followResp);
//                responseHtml = followResp.body();
//                statusCode = followResp.statusCode();
//
//                if (statusCode == 301 || statusCode == 302 || statusCode == 303 || statusCode == 307) {
//                    String loc = followResp.headers().firstValue("Location").orElse(null);
//
//
//                    if (loc != null) {
//                        followReq = HttpRequest.newBuilder()
//                                .uri(URI.create(redirUrl))
//                                .header("User-Agent", USER_AGENT)
//                                .header("Accept", "text/html,application/xhtml+xml,*//*;q=0.8")
//                                .header("Accept-Language", getAcceptLanguageHeader())
//                                .header("Referer", actionUrl)
//                                .GET();
//                        cookieManager.applyToRequest(followReq);
//                        followResp = httpClient.send(followReq.build(), HttpResponse.BodyHandlers.ofString());
//                        cookieManager.ingestCookiesFromResponse(followResp);
//                        responseHtml = followResp.body();
//                        statusCode = followResp.statusCode();
//                    }
//                }
//            }
//*/
//            if (targetForm != null) {
//                if (targetForm.action != null && !targetForm.action.isEmpty()) {
//                    actionUrl = resolveUrl(targetForm.action);
//                }
//                // Intégrer tous les champs cachés (CSRF, tokens, namespace portlet...)
//                postParams.putAll(targetForm.hiddenFields);
//
//                // Affecter les 3 entrées du formulaire :
//                // 1. Nom
//                if (targetForm.inputNames.size() >= 13) {
//                    postParams.put(targetForm.inputNames.get(12), nom != null ? nom : "");
//                } else {
//                    postParams.put(nom_url, nom != null ? nom : "");
//                }
//
//                // 2. Prénom
//                if (targetForm.inputNames.size() >= 14) {
//                    postParams.put(targetForm.inputNames.get(13), prenom != null ? prenom : "");
//                } else {
//                    postParams.put(prenom_url, prenom != null ? prenom : "");
//                }
//
//                // 3. Date de Naissance
//                if (targetForm.dateInputName != null) {
//                    postParams.put(targetForm.dateInputName, dateNaissance != null ? dateNaissance : "");
//                } else if (targetForm.inputNames.size() >= 15) {
//                    postParams.put(targetForm.inputNames.get(14), dateNaissance != null ? dateNaissance : "");
//                } else {
//                    postParams.put(d_naiss_url, dateNaissance != null ? dateNaissance : "");
//                }
//
//                if (targetForm.submitButtonName != null) {
//                    postParams.put(targetForm.submitButtonName, "Rechercher");
//                } else
//                    postParams.put("_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_Rechercher", "");
//
//            } else {
//                postParams.put(nom_url, nom != null ? nom : "");
//                postParams.put(prenom_url, prenom != null ? prenom : "");
//                postParams.put(d_naiss_url, dateNaissance != null ? dateNaissance : "");
//                postParams.put("action", "Rechercher");
//            }
//
//            String postBody = buildFormEncodedBody(postParams);
//
//            HttpRequest.Builder postReq = HttpRequest.newBuilder()
//                    .uri(URI.create(actionUrl))
//                    .timeout(Duration.ofSeconds(15))
//                    .header("User-Agent", USER_AGENT)
//                    .header("Content-Type", "multipart/form-data")
//                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
//                    .header("Accept-Language", getAcceptLanguageHeader())
//                    .header("Referer", RECHERCHE_PP_URL)
//                    .header("Origin", "https://sidjilcom.cnrc.dz")
//                    .POST(HttpRequest.BodyPublishers.ofString(postBody));
//            cookieManager.applyToRequest(postReq);
//
//            HttpResponse<String> postResp = httpClient.send(postReq.build(), HttpResponse.BodyHandlers.ofString());
//            cookieManager.ingestCookiesFromResponse(postResp);
//            responseHtml = postResp.body();
//            statusCode = postResp.statusCode();
//
//            // Si redirection 302/301, suivre pour obtenir le résultat
//
////            if (statusCode == 301 || statusCode == 302 || statusCode == 303 || statusCode == 307) {
//            String loc = postResp.headers().firstValue("Location").orElse(null);
//            if (loc != null) {
//                String redirUrl = resolveUrl(loc);
//                HttpRequest.Builder followReq = HttpRequest.newBuilder()
//                        .uri(URI.create(redirUrl))
//                        .header("User-Agent", USER_AGENT)
//                        .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
//                        .header("Accept-Language", getAcceptLanguageHeader())
//                        .header("Referer", actionUrl)
//                        .GET();
//                cookieManager.applyToRequest(followReq);
//                HttpResponse<String> followResp = httpClient.send(followReq.build(), HttpResponse.BodyHandlers.ofString());
//                cookieManager.ingestCookiesFromResponse(followResp);
//                responseHtml = followResp.body();
//                statusCode = followResp.statusCode();
//                //          }
//            }
//
//            // =========================================================================
//            // ÉTAPE 8 : TESTER SI LE MESSAGE D'ERREUR DÉDIÉ EST AFFICHÉ
//            // =========================================================================
//            SearchResult result = evaluateSearchResult(responseHtml, statusCode);
//            log("[8/9] Analyse du résultat de recherche : " + result.getFormattedResult());
//            return result;
//
//        } catch (Exception ex) {
//            log("Erreur lors de la soumission de la recherche: " + ex.getMessage());
//            return SearchResult.error(ex.getMessage(), 500);
//        }
//    }
public SearchResult searchPersonnePhysique(String nom, String prenom, String dateNaissance) {
    log("[7/9] Remplissage du Formulaire N°2 (Personne Physique) & Lancement de la recherche :");
    log("  • Nom             : " + (nom != null ? nom : ""));
    log("  • Prénom          : " + (prenom != null ? prenom : ""));
    log("  • Date Naissance  : " + (dateNaissance != null ? dateNaissance : ""));
    try {
        // 1. Ensure search page is loaded
        String formPageHtml = this.lastRecherchePpHtml;
        if (formPageHtml == null || formPageHtml.isEmpty()) {
            formPageHtml = selectRecherchePersonnePhysique();
        }
        String token="";
        Matcher matcher = AUTH_TOKEN_PATTERN.matcher(this.lastRecherchePpHtml);
        if (matcher.find()) {
            token = matcher.group(1);
        }
        HttpResponse<String> postResp_ = sendSearch(nom,prenom,dateNaissance,cookieManager.getCookieHeaderString(),token,"0",true);
        cookieManager.ingestCookiesFromResponse(postResp_);

        String responseHtml_ = postResp_.body();
        int statusCode_ = postResp_.statusCode();
        // 2. Identify Namespace (CRITICAL for Liferay)
        String namespace = "_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_";
        String actionUrl = RECHERCHE_PP_URL + "?p_p_id=dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK&p_p_lifecycle=1&p_p_state=normal&p_p_mode=view&" + namespace + "javax.portlet.action=action";

        // 3. Prepare parameters (Dynamic hidden fields + Search inputs)
        Map<String, String> postParams = new LinkedHashMap<>();
        List<FormInfo> forms = parseForms(formPageHtml);
        if (!forms.isEmpty()) {
            // Use the form with the search fields, usually index 2 based on your logic
            FormInfo targetForm = forms.size() >= 3 ? forms.get(2) : forms.get(0);
            postParams.putAll(targetForm.hiddenFields);
        }

        postParams.put(namespace + "nom", nom != null ? nom : "");
        postParams.put(namespace + "prenom", prenom != null ? prenom : "");
        postParams.put(namespace + "d_naiss", dateNaissance != null ? dateNaissance : "");

        // 4. Build proper MULTIPART body (Fixes the 302 return-to-page error)
        String boundary = "----WebKitFormBoundary" + Long.toHexString(System.currentTimeMillis());
        StringBuilder multipartBody = new StringBuilder();
        for (Map.Entry<String, String> entry : postParams.entrySet()) {
            multipartBody.append("--").append(boundary).append("\r\n")
                    .append("Content-Disposition: form-data; name=\"").append(entry.getKey()).append("\"\r\n\r\n")
                    .append(entry.getValue()).append("\r\n");
        }
        multipartBody.append("--").append(boundary).append("--\r\n");

        // 5. Build and send the POST request
        HttpRequest.Builder postReq = HttpRequest.newBuilder()
                .uri(URI.create(actionUrl))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("X-Requested-With", "XMLHttpRequest") // Critical for Portlet Action
                .header("Accept", "*/*")
                .header("Referer", RECHERCHE_PP_URL)
                .POST(HttpRequest.BodyPublishers.ofString(multipartBody.toString()));

        cookieManager.applyToRequest(postReq);
        HttpResponse<String> postResp = httpClient.send(postReq.build(), HttpResponse.BodyHandlers.ofString());
        cookieManager.ingestCookiesFromResponse(postResp);

        String responseHtml = postResp.body();
        int statusCode = postResp.statusCode();

        // 6. Handle Redirect (Liferay usually redirects after an action)
        if (statusCode == 301 || statusCode == 302 || statusCode == 303) {
            String loc = postResp.headers().firstValue("Location").orElse(null);
            if (loc != null) {
                HttpRequest.Builder followReq = HttpRequest.newBuilder()
                        .uri(URI.create(resolveUrl(loc)))
                        .header("User-Agent", USER_AGENT)
                        .header("X-Requested-With", "XMLHttpRequest") // Maintain AJAX context
                        .GET();

                cookieManager.applyToRequest(followReq);
                HttpResponse<String> followResp = httpClient.send(followReq.build(), HttpResponse.BodyHandlers.ofString());
                cookieManager.ingestCookiesFromResponse(followResp);
                responseHtml = followResp.body();
                statusCode = followResp.statusCode();
            }
        }

        // 7. Analyze result
        SearchResult result = evaluateSearchResult(responseHtml, statusCode);
        log("[8/9] Analyse du résultat de recherche : " + result.getFormattedResult());
        return result;

    } catch (Exception ex) {
        log("Erreur lors de la soumission de la recherche: " + ex.getMessage());
        return SearchResult.error(ex.getMessage(), 500);
    }
}
    // =========================================================================
    // ÉTAPE 8 (Détails) : TEST DU MESSAGE DE RÉSULTAT
    // =========================================================================
    public SearchResult evaluateSearchResult(String html, int statusCode) {
        if (html == null || html.isEmpty()) {
            return SearchResult.noResult("Aucune réponse HTML reçue du serveur", statusCode);
        }

        // Test explicite de la chaîne exacte demandée :
        // "Erreur:il n'y a pas de résultat pour les critères sélectionnés."
        if (html.contains("Erreur:il n'y a pas de résultat pour les critères sélectionnés.") ||
            html.contains("il n'y a pas de résultat pour les critères sélectionnés") ||
            html.contains("لا توجد نتائج مطابقة لمعايير البحث") ||
            html.contains("Aucun résultat pour les critères sélectionnés")) {
            return SearchResult.noResult(SearchResult.EXACT_NO_RESULT_MESSAGE, statusCode);
        }

        // Rechercher une alerte Liferay standard
        String alert = extractAlertOrError(html);
        if (alert != null) {
            if (alert.toLowerCase().contains("aucun") || alert.toLowerCase().contains("pas de résultat") || alert.toLowerCase().contains("critères")) {
                return SearchResult.noResult(SearchResult.EXACT_NO_RESULT_MESSAGE, statusCode);
            }
            return new SearchResult(false, true, alert, alert, statusCode, alert);
        }

        // Vérifier si un tableau de résultats commerçants est présent
        if (html.contains("table") && (html.contains("Registre de Commerce") || html.contains("Commerçant") || html.contains("Dénomination") || html.contains("N° RC"))) {
            String extractedTableSummary = extractTableSummary(html);
            return SearchResult.found(extractedTableSummary, statusCode);
        }

        // Par défaut si pas d'autre résultat trouvé
        return SearchResult.noResult(SearchResult.EXACT_NO_RESULT_MESSAGE, statusCode);
    }

    // =========================================================================
    // ÉTAPE 9 : VISITER LA PAGE AVEC LE BOUTON PERSONNE PHYSIQUE ET RÉINITIALISER
    // =========================================================================
    public boolean resetAndReturnToRecherchePP() {
        log("[9/9] Visite de la page contenant le bouton Personne Physique pour réinitialiser la session avant la prochaine recherche...");
        try {
            // Re-charger la page recherchePP.jsp avec un nouveau GET propre
            String freshHtml = selectRecherchePersonnePhysique();
            return freshHtml != null && !freshHtml.isEmpty();
        } catch (Exception ex) {
            log("Erreur lors de la réinitialisation vers Recherche PP: " + ex.getMessage());
            return false;
        }
    }

    // =========================================================================
    // UTILITAIRES INTERNES DE PARSING HTML & ENCODAGE
    // =========================================================================

    private String getAcceptLanguageHeader() {
        if ("ar_SA".equalsIgnoreCase(currentLanguage)) {
            return "ar-DZ,ar;q=0.9,fr;q=0.8,en;q=0.7";
        }
        return "fr-FR,fr;q=0.9,ar;q=0.8,en;q=0.7";
    }

    private String resolveUrl(String location) {
        if (location == null) return SITE_ROOT_URL;
        if (location.startsWith("http://") || location.startsWith("https://")) {
            return location;
        }
        return "https://sidjilcom.cnrc.dz" + (location.startsWith("/") ? "" : "/") + location;
    }

    private String buildFormEncodedBody(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (sb.length() > 0) sb.append("&");
            sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8));
            sb.append("=");
            sb.append(URLEncoder.encode(entry.getValue() != null ? entry.getValue() : "", StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private String extractValue(String html, String... patterns) {
        if (html == null) return null;
        for (String pat : patterns) {
            Matcher m = Pattern.compile(pat, Pattern.CASE_INSENSITIVE).matcher(html);
            if (m.find()) {
                return m.group(1).trim();
            }
        }
        return null;
    }

    private String extractAlertOrError(String html) {
        if (html == null) return null;
        Pattern alertPattern = Pattern.compile("<div[^>]*class=[\"'][^\"']*(?:alert|portlet-msg)[^\"']*[\"'][^>]*>([\\s\\S]*?)</div>", Pattern.CASE_INSENSITIVE);
        Matcher m = alertPattern.matcher(html);
        if (m.find()) {
            return cleanHtml(m.group(1));
        }
        Pattern spanPattern = Pattern.compile("<span[^>]*class=[\"'][^\"']*(?:alert|portlet-msg|message|error)[^\"']*[\"'][^>]*>([\\s\\S]*?)</span>", Pattern.CASE_INSENSITIVE);
        Matcher ms = spanPattern.matcher(html);
        if (ms.find()) {
            return cleanHtml(ms.group(1));
        }
        return null;
    }

    private String extractTableSummary(String html) {
        Pattern rowPattern = Pattern.compile("<tr[^>]*>([\\s\\S]*?)</tr>", Pattern.CASE_INSENSITIVE);
        Matcher m = rowPattern.matcher(html);
        int rows = 0;
        StringBuilder sb = new StringBuilder();
        while (m.find() && rows < 3) {
            String rowContent = cleanHtml(m.group(1));
            if (!rowContent.isEmpty() && !rowContent.contains("N°")) {
                rows++;
                if (sb.length() > 0) sb.append(" | ");
                sb.append(rowContent);
            }
        }
        return sb.length() > 0 ? "Commerçant trouvé : " + sb.toString() : "Commerçant trouvé dans les registres";
    }

    private String cleanHtml(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&eacute;", "é")
                .replace("&egrave;", "è")
                .replace("&agrave;", "à")
                .replace("&quot;", "\"")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private List<FormInfo> parseForms(String html) {
        List<FormInfo> list = new ArrayList<>();
        if (html == null) return list;

        Pattern formPattern = Pattern.compile("<form([^>]*)>([\\s\\S]*?)</form>", Pattern.CASE_INSENSITIVE);
        Matcher formMatcher = formPattern.matcher(html);
        int index = 0;

        while (formMatcher.find()) {
            index++;
            String formAttrs = formMatcher.group(1);
            String formContent = formMatcher.group(2);

            FormInfo info = new FormInfo();
            info.formIndex = index;
            info.action = extractAttribute(formAttrs, "action");
            info.method = extractAttribute(formAttrs, "method");
            if (info.method == null || info.method.isEmpty()) info.method = "POST";

            // Extraire tous les inputs
            Pattern inputPattern = Pattern.compile("<input([^>]*)>", Pattern.CASE_INSENSITIVE);
            Matcher im = inputPattern.matcher(formContent);
            while (im.find()) {
                String attrs = im.group(1);
                String name = extractAttribute(attrs, "name");
                String type = extractAttribute(attrs, "type");
                String value = extractAttribute(attrs, "value");

                if (name == null || name.isEmpty()) continue;
                if (type == null) type = "text";

                if ("hidden".equalsIgnoreCase(type)) {
                    info.hiddenFields.put(name, value != null ? value : "");
                } else if ("submit".equalsIgnoreCase(type) || "button".equalsIgnoreCase(type)) {
                    info.submitButtonName = name;
                    info.submitButtonValue = value;
                } else {
                    info.inputNames.add(name);
                    if (name.toLowerCase().contains("date") || (type.equalsIgnoreCase("date"))) {
                        info.dateInputName = name;
                    }
                }
            }
            list.add(info);
        }
        return list;
    }
private void senariozero(){



            // HttpClient with automatic cookie management
            try (CloseableHttpClient httpClient = HttpClients.custom()
                    .setUserAgent("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/157.0.0.0 Safari/537.36")
                    .build()) {

                System.out.println("Step 1: Logging in...");
                HttpPost loginPost = new HttpPost("https://sidjilcom.cnrc.dz/web/sidjilcom/login?p_p_id=com_liferay_login_web_portlet_LoginPortlet&p_p_lifecycle=1&p_p_state=normal&p_p_mode=view&_com_liferay_login_web_portlet_LoginPortlet_javax.portlet.action=%2Flogin%2Flogin&_com_liferay_login_web_portlet_LoginPortlet_mvcRenderCommandName=%2Flogin%2Flogin");

                List<NameValuePair> loginParams = new ArrayList<>();
                loginParams.add(new BasicNameValuePair("_com_liferay_login_web_portlet_LoginPortlet_login", "daira-22-telagh"));
                loginParams.add(new BasicNameValuePair("_com_liferay_login_web_portlet_LoginPortlet_password", "Djezzy22"));
                loginPost.setEntity(new UrlEncodedFormEntity(loginParams));
                loginPost.setHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9");

                try (CloseableHttpResponse response = httpClient.execute(loginPost)) {
                    System.out.println("Login Status: " + response.getCode());
                    EntityUtils.consume(response.getEntity());
                }

                System.out.println("Step 2: Accessing Search Page...");
                HttpGet searchGet = new HttpGet("https://sidjilcom.cnrc.dz/fr/group/sidjilcom/repertoire-des-commercants?p_p_id=dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK&p_p_lifecycle=0&p_p_state=normal&p_p_mode=view&_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_mvcPath=%2FrecherchePP.jsp");
                try (CloseableHttpResponse response = httpClient.execute(searchGet)) {
                    String html = EntityUtils.toString(response.getEntity());
                    // In a browser-like scenario, you might need to extract a CSRF token (Liferay.authToken) from here
                }

                System.out.println("Step 3: Performing Detailed Search (Multipart)...");
                HttpPost actionPost = new HttpPost("https://sidjilcom.cnrc.dz/fr/group/sidjilcom/repertoire-des-commercants?p_p_id=dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK&p_p_lifecycle=1&p_p_state=normal&p_p_mode=view&_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_javax.portlet.action=action");

                // Reconstructing the EXACT multipart body as seen in DevTools
                HttpEntity multipartEntity = MultipartEntityBuilder.create()
                        .addTextBody("_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_nom", "BENALIA")
                        .addTextBody("_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_prenom", "MOHAMED")
                        // Add all other fields recorded in the Network tab payload
                        .build();

                actionPost.setEntity(multipartEntity);
                actionPost.setHeader("X-Requested-With", "XMLHttpRequest");

                try (CloseableHttpResponse response = httpClient.execute(actionPost)) {
                    System.out.println("Search Status: " + response.getCode());
                    String resultHtml = EntityUtils.toString(response.getEntity());
                    System.out.println("Result received (" + resultHtml.length() + " bytes)");
                }
            }catch (Exception e){}
        }



        private static final String PORTAL_URL = "https://sidjilcom.cnrc.dz";
        private static final String LAYOUT_URL =
                "https://sidjilcom.cnrc.dz/group/sidjilcom/repertoire-des-commercants";
        private static final String PORTLET_ID =
                "dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK";
        private static final String NAMESPACE = "_" + PORTLET_ID + "_";
        private static final String DEFAULT_MVC_PATH = "/recherchePP.jsp";
        private static final String DEFAULT_AUTH_TOKEN = "HG0Sie51";

        public static HttpResponse<String> sendSearch(
                String nom,
                String prenom,
                String dNaiss,         // Expected format in this snippet: dd/MM/yyyy (%d/%m/%Y)
                String cookieHeader,   // Active Liferay session cookies (e.g. COOKIE_SUPPORT=...; GUEST_LANGUAGE_ID=fr_FR; ...)
                String authToken,      // Defaults to HG0Sie51 from snippet; update per session if rotated
                String lifecycle,      // "1" = portlet actionURL, "2" = portlet resourceURL, "0" = render
                boolean prefixFields   // true -> _<portletId>_nom; false -> nom (check rendered <input name="...">)
        ) throws Exception
        {

            String effectiveAuth = (authToken != null && !authToken.isBlank())
                    ? authToken
                    : DEFAULT_AUTH_TOKEN;
            String effectiveLifecycle = (lifecycle != null && !lifecycle.isBlank())
                    ? lifecycle
                    : "1";

            // Build Liferay portlet endpoint URL matching Liferay.currentURL structure
            Map<String, String> queryParams = new LinkedHashMap<>();
            queryParams.put("p_p_id", PORTLET_ID);
            queryParams.put("p_p_lifecycle", effectiveLifecycle);
            queryParams.put("p_p_state", "normal");
            queryParams.put("p_p_mode", "view");
            queryParams.put("p_p_auth", effectiveAuth);
            queryParams.put(NAMESPACE + "mvcPath", DEFAULT_MVC_PATH);

            String queryString = queryParams.entrySet().stream()
                    .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                    .collect(Collectors.joining("&"));

            URI endpointUri = URI.create(LAYOUT_URL + "?" + queryString);

            // Form body fields (nom, prenom, d_naiss)
            String nomKey = prefixFields ? NAMESPACE + "nom" : "nom";
            String prenomKey = prefixFields ? NAMESPACE + "prenom" : "prenom";
            String dNaissKey = prefixFields ? NAMESPACE + "d_naiss" : "d_naiss";

            Map<String, String> formParams = new LinkedHashMap<>();
            formParams.put(nomKey, nom);
            formParams.put(prenomKey, prenom);
            formParams.put(dNaissKey, dNaiss);
            formParams.put("p_auth", effectiveAuth);

            String formBody = formParams.entrySet().stream()
                    .map(e -> encode(e.getKey()) + "=" + encode(e.getValue() != null ? e.getValue() : ""))
                    .collect(Collectors.joining("&"));

            HttpClient client = HttpClient.newBuilder()
                    .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(15))
                    .build();

            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(endpointUri)
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
                    .header("Origin", PORTAL_URL)
                    .header("Referer", LAYOUT_URL)
                    .header("User-Agent", "Mozilla/5.0")
                    .POST(HttpRequest.BodyPublishers.ofString(formBody));

            if (cookieHeader != null && !cookieHeader.isBlank()) {
                requestBuilder.header("Cookie", cookieHeader);
            }

            return client.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
        }

        private static String encode(String value) {
            return URLEncoder.encode(value, StandardCharsets.UTF_8);
        }

    public SearchResult searchPersonnePhysique2(String nom, String prenom, String dateNaissance) {
        try {
            // 1. Fresh GET of the form: cookies + Liferay.authToken + hidden fields
            String html = selectRecherchePersonnePhysique();
            Matcher m = AUTH_TOKEN_PATTERN.matcher(html);
            String pAuth = m.find() ? m.group(1) : "";

            String portletId = "dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK";
            String ns = "_" + portletId + "_";
            String base = "https://sidjilcom.cnrc.dz/fr/group/sidjilcom/repertoire-des-commercants";

            // 2. Action URL built from the base, NOT from RECHERCHE_PP_URL
            String actionUrl = base
                    + "?p_p_id=" + portletId
                    + "&p_p_lifecycle=1&p_p_state=normal&p_p_mode=view"
                    + "&" + ns + "javax.portlet.action=action"
                    + "&p_auth=" + URLEncoder.encode(pAuth, StandardCharsets.UTF_8);

            // 3. Hidden fields from the form that actually contains the "nom" input
            Map<String, String> params = new LinkedHashMap<>();
            parseForms(html).stream()
                    .filter(f -> f.inputNames.stream().anyMatch(n -> n.endsWith("_nom")))
                    .findFirst()
                    .ifPresent(f -> params.putAll(f.hiddenFields));
            params.put(ns + "nom", nom);
            params.put(ns + "prenom", prenom);
            params.put(ns + "d_naiss", dateNaissance == null ? "" : dateNaissance);

            // 4. Multipart body
            String boundary = "----WebKitFormBoundary" + Long.toHexString(System.nanoTime());
            StringBuilder body = new StringBuilder();
            params.forEach((k, v) -> body.append("--").append(boundary).append("\r\n")
                    .append("Content-Disposition: form-data; name=\"").append(k).append("\"\r\n\r\n")
                    .append(v).append("\r\n"));
            body.append("--").append(boundary).append("--\r\n");

            HttpRequest.Builder post = HttpRequest.newBuilder()
                    .uri(URI.create(actionUrl))
                    .timeout(Duration.ofSeconds(30))
                    .header("User-Agent", USER_AGENT)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .header("Origin", "https://sidjilcom.cnrc.dz")
                    .header("Referer", RECHERCHE_PP_URL)   // no X-Requested-With
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
            cookieManager.applyToRequest(post);

            HttpResponse<String> resp = httpClient.send(post.build(), HttpResponse.BodyHandlers.ofString());
            cookieManager.ingestCookiesFromResponse(resp);
            log("POST -> HTTP " + resp.statusCode());

            String responseHtml = resp.body();
            int status = resp.statusCode();

            // 5. Follow the 302: Location should be the lifecycle=0 ... javax.portlet.action=action URL
            if (status >= 301 && status <= 303) {
                String loc = resolveUrl(resp.headers().firstValue("Location").orElseThrow());
                log("Redirected to: " + loc);
                HttpRequest.Builder get = HttpRequest.newBuilder()
                        .uri(URI.create(loc))
                        .header("User-Agent", USER_AGENT)
                        .header("Referer", RECHERCHE_PP_URL)
                        .GET();
                cookieManager.applyToRequest(get);
                HttpResponse<String> r2 = httpClient.send(get.build(), HttpResponse.BodyHandlers.ofString());
                cookieManager.ingestCookiesFromResponse(r2);
                responseHtml = r2.body();
                status = r2.statusCode();
            }
            return evaluateSearchResult(responseHtml, status);
        } catch (Exception ex) {
            return SearchResult.error(ex.getMessage(), 500);
        }
    }


    private String extractAttribute(String tagAttrs, String attrName) {
        Pattern p = Pattern.compile(attrName + "=[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(tagAttrs);
        return m.find() ? m.group(1) : "";
    }
}
