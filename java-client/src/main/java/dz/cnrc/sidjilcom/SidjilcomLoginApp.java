package dz.cnrc.sidjilcom;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

/**
 * SidjilcomLoginApp - GUI Java Desktop Application for Sidjilcom (CNRC)
 * 
 * Provides a Java Swing window with:
 * - JTextField for username/login
 * - JPasswordField for password (with show/hide toggle)
 * - JTextField for session cookies (use cookies with login request or direct cookie session)
 * - JButton that executes the exact HTTP POST request matching the web interface:
 *   https://sidjilcom.cnrc.dz/web/sidjilcom/login
 * - Live diagnostic log console displaying headers, cookies, tokens, and server status.
 */
public class SidjilcomLoginApp extends JFrame {

    static {
        // Débloquer l'en-tête "Cookie" restreint par défaut dans java.net.http.HttpClient
        System.setProperty("jdk.httpclient.allowRestrictedHeaders", "cookie,Cookie");
    }

    private static final String LOGIN_URL = "https://sidjilcom.cnrc.dz/web/sidjilcom/login";
    public static final String TARGET_REPERTOIRE_URL = "https://sidjilcom.cnrc.dz/group/sidjilcom/repertoire-des-commercants";
    public static final String TARGET_RECHERCHE_PP_URL = "https://sidjilcom.cnrc.dz/group/sidjilcom/repertoire-des-commercants?p_p_id=dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK&p_p_lifecycle=0&p_p_state=normal&p_p_mode=view&_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_mvcPath=%2FrecherchePP.jsp";
    public static final String RECHERCHE_PP_REDIRECT_PATH = "/group/sidjilcom/repertoire-des-commercants?p_p_id=dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK&p_p_lifecycle=0&p_p_state=normal&p_p_mode=view&_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_mvcPath=%2FrecherchePP.jsp";
    private static final String REDIRECT_PATH = RECHERCHE_PP_REDIRECT_PATH;
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36";
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    /**
     * Décode de manière sûre le corps de réponse HTTP (prend en compte gzip ou UTF-8 standard).
     */
    private static String decodeResponseBody(HttpResponse<byte[]> response) {
        if (response == null || response.body() == null) {
            return "";
        }
        byte[] bytes = response.body();
        if (bytes.length == 0) {
            return "";
        }
        String encoding = response.headers().firstValue("Content-Encoding").orElse("");
        if ("gzip".equalsIgnoreCase(encoding)) {
            try (ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
                 GZIPInputStream gzis = new GZIPInputStream(bais);
                 InputStreamReader reader = new InputStreamReader(gzis, StandardCharsets.UTF_8);
                 BufferedReader br = new BufferedReader(reader)) {
                return br.lines().collect(Collectors.joining("\n"));
            } catch (Exception e) {
                return new String(bytes, StandardCharsets.UTF_8);
            }
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    // UI Components
    private JTextField usernameField;
    private JPasswordField passwordField;
    private JCheckBox showPasswordCheckbox;
    private JCheckBox rememberMeCheckbox;
    private JTextField customCookiesField;
    private JCheckBox useCookiesCheckbox;
    private JButton pasteCookiesButton;
    private JButton testCookieAuthButton;
    private JButton loginButton;
    private JButton openRepertoireButton;
    private JButton openRecherchePPButton;
    private JButton openXlsxButton;
    private JButton inspectCookiesButton;
    private JButton clearLogsButton;
    private JTextArea logArea;
    private JLabel statusLabel;
    private JProgressBar progressBar;

    private XlsxFormBatchWindow xlsxWindow;

    // HTTP Client with Session Cookie Manager
    private final SessionCookieManager sessionCookieManager;
    private final HttpClient httpClient;

    public SidjilcomLoginApp() {
        super("Sidjilcom CNRC - Client d'Authentification (Liferay)");
        
        // Initialize custom session cookie manager to handle all cookies and 302 redirects
        this.sessionCookieManager = new SessionCookieManager();
        this.httpClient = HttpClient.newBuilder()
                .cookieHandler(this.sessionCookieManager)
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NEVER) // Manage redirects manually to inspect session cookies & Location header
                .build();

        initComponents();
    }

    private void initComponents() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(850, 700);
        setMinimumSize(new Dimension(750, 600));
        setLocationRelativeTo(null); // Center on screen

        // Use modern look and feel if available
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }

        JPanel mainPanel = new JPanel(new BorderLayout(12, 12));
        mainPanel.setBorder(new EmptyBorder(16, 16, 16, 16));
        mainPanel.setBackground(new Color(245, 247, 250));

        // 1. Header Panel
        JPanel headerPanel = createHeaderPanel();
        mainPanel.add(headerPanel, BorderLayout.NORTH);

        // 2. Center Panel: Form + Output Logs
        JPanel centerPanel = new JPanel(new BorderLayout(12, 12));
        centerPanel.setOpaque(false);

        JPanel formPanel = createFormPanel();
        centerPanel.add(formPanel, BorderLayout.NORTH);

        JPanel logPanel = createLogPanel();
        centerPanel.add(logPanel, BorderLayout.CENTER);

        mainPanel.add(centerPanel, BorderLayout.CENTER);

        // 3. Status Footer
        JPanel footerPanel = createFooterPanel();
        mainPanel.add(footerPanel, BorderLayout.SOUTH);

        setContentPane(mainPanel);
    }

    private JPanel createHeaderPanel() {
        JPanel header = new JPanel(new BorderLayout(8, 8));
        header.setOpaque(false);

        JLabel title = new JLabel("Centre National du Registre du Commerce (CNRC)");
        title.setFont(new Font("SansSerif", Font.BOLD, 18));
        title.setForeground(new Color(24, 43, 73));

        JLabel subtitle = new JLabel("Portail Sidjilcom - Interface d'authentification HTTP POST (Liferay Portal)");
        subtitle.setFont(new Font("SansSerif", Font.PLAIN, 12));
        subtitle.setForeground(new Color(90, 105, 120));

        header.add(title, BorderLayout.NORTH);
        header.add(subtitle, BorderLayout.SOUTH);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(210, 218, 226)));

        return header;
    }

    private JPanel createFormPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(Color.WHITE);
        form.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(220, 226, 235), 1, true),
                new EmptyBorder(14, 18, 14, 18)
        ));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(6, 6, 6, 6);

        // Username / Login
        JLabel userLabel = new JLabel("Identifiant / Login :");
        userLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 0.2;
        form.add(userLabel, gbc);

        usernameField = new JTextField();
        usernameField.setFont(new Font("SansSerif", Font.PLAIN, 13));
        usernameField.setToolTipText("Entrez votre identifiant de compte Sidjilcom (ex: email ou nom d'utilisateur)");
        gbc.gridx = 1;
        gbc.gridy = 0;
        gbc.weightx = 0.8;
        form.add(usernameField, gbc);

        // Password
        JLabel passLabel = new JLabel("Mot de passe :");
        passLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        gbc.gridx = 0;
        gbc.gridy = 1;
        gbc.weightx = 0.2;
        form.add(passLabel, gbc);

        passwordField = new JPasswordField();
        passwordField.setFont(new Font("SansSerif", Font.PLAIN, 13));
        gbc.gridx = 1;
        gbc.gridy = 1;
        gbc.weightx = 0.8;
        form.add(passwordField, gbc);

        // Options: Show password & Remember me
        JPanel optionsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        optionsPanel.setOpaque(false);

        showPasswordCheckbox = new JCheckBox("Afficher mot de passe");
        showPasswordCheckbox.setOpaque(false);
        showPasswordCheckbox.setFont(new Font("SansSerif", Font.PLAIN, 12));
        showPasswordCheckbox.addActionListener(e -> {
            if (showPasswordCheckbox.isSelected()) {
                passwordField.setEchoChar((char) 0);
            } else {
                passwordField.setEchoChar('•');
            }
        });
        optionsPanel.add(showPasswordCheckbox);

        rememberMeCheckbox = new JCheckBox("Auto-connexion (Remember Me)");
        rememberMeCheckbox.setOpaque(false);
        rememberMeCheckbox.setFont(new Font("SansSerif", Font.PLAIN, 12));
        optionsPanel.add(rememberMeCheckbox);

        gbc.gridx = 1;
        gbc.gridy = 2;
        form.add(optionsPanel, gbc);

        // Cookies input (Use cookies with login request)
        JLabel cookiesLabel = new JLabel("Cookies de Session :");
        cookiesLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        gbc.gridx = 0;
        gbc.gridy = 3;
        gbc.weightx = 0.2;
        form.add(cookiesLabel, gbc);

        customCookiesField = new JTextField();
        customCookiesField.setFont(new Font("Monospaced", Font.PLAIN, 12));
        customCookiesField.setToolTipText("Optionnel: Saisissez ou collez des cookies de session (ex: COOKIE_SUPPORT=true; JSESSIONID=...; cookiesession1=...; SID=...)");
        gbc.gridx = 1;
        gbc.gridy = 3;
        gbc.weightx = 0.8;
        form.add(customCookiesField, gbc);

        // Cookie management options and actions
        JPanel cookieOptionsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        cookieOptionsPanel.setOpaque(false);

        useCookiesCheckbox = new JCheckBox("Utiliser ces cookies avec la requête de connexion", true);
        useCookiesCheckbox.setOpaque(false);
        useCookiesCheckbox.setFont(new Font("SansSerif", Font.BOLD, 12));
        useCookiesCheckbox.setForeground(new Color(24, 43, 73));
        cookieOptionsPanel.add(useCookiesCheckbox);

        pasteCookiesButton = new JButton("Coller du Presse-Papier");
        pasteCookiesButton.setFont(new Font("SansSerif", Font.PLAIN, 11));
        pasteCookiesButton.setFocusPainted(false);
        pasteCookiesButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        pasteCookiesButton.setToolTipText("Colle la chaîne de cookies depuis votre presse-papier");
        pasteCookiesButton.addActionListener(e -> pasteCookiesFromClipboard());
        cookieOptionsPanel.add(pasteCookiesButton);

        testCookieAuthButton = new JButton("Tester Session Directe avec Cookies");
        testCookieAuthButton.setFont(new Font("SansSerif", Font.BOLD, 11));
        testCookieAuthButton.setBackground(new Color(235, 245, 255));
        testCookieAuthButton.setForeground(new Color(24, 119, 242));
        testCookieAuthButton.setFocusPainted(false);
        testCookieAuthButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        testCookieAuthButton.setToolTipText("Teste si les cookies saisis permettent un accès immédiat au Répertoire des Commerçants sans ressaisir le mot de passe");
        testCookieAuthButton.addActionListener(e -> testDirectCookieAuthentication());
        cookieOptionsPanel.add(testCookieAuthButton);

        gbc.gridx = 1;
        gbc.gridy = 4;
        gbc.insets = new Insets(2, 6, 6, 6);
        form.add(cookieOptionsPanel, gbc);

        // Action Buttons
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        buttonPanel.setOpaque(false);

        loginButton = new JButton("Ouvrir une session (Exécuter POST)");
        loginButton.setFont(new Font("SansSerif", Font.BOLD, 13));
        loginButton.setBackground(new Color(24, 119, 242));
        loginButton.setForeground(Color.WHITE);
        loginButton.setFocusPainted(false);
        loginButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        loginButton.addActionListener(e -> performLoginAction());
        buttonPanel.add(loginButton);

        openRepertoireButton = new JButton("Ouvrir Répertoire des Commerçants");
        openRepertoireButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        openRepertoireButton.setBackground(new Color(16, 149, 193));
        openRepertoireButton.setForeground(Color.WHITE);
        openRepertoireButton.setFocusPainted(false);
        openRepertoireButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        openRepertoireButton.setToolTipText("Ouvre https://sidjilcom.cnrc.dz/group/sidjilcom/repertoire-des-commercants");
        openRepertoireButton.addActionListener(e -> openRepertoireInBrowser());
        buttonPanel.add(openRepertoireButton);

        openRecherchePPButton = new JButton("Accéder Recherche PP (recherchePP.jsp)");
        openRecherchePPButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        openRecherchePPButton.setBackground(new Color(112, 51, 180));
        openRecherchePPButton.setForeground(Color.WHITE);
        openRecherchePPButton.setFocusPainted(false);
        openRecherchePPButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        openRecherchePPButton.setToolTipText("Exécute la requête GET Recherche (/repertoire-des-commercants) puis, après sa réponse, la requête GET vers recherchePP.jsp");
        openRecherchePPButton.addActionListener(e -> new Thread(this::executeRechercheThenRecherchePPFlow).start());
        buttonPanel.add(openRecherchePPButton);

        openXlsxButton = new JButton("Traitement Excel XLSX (2ème Fenêtre)");
        openXlsxButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        openXlsxButton.setBackground(new Color(40, 167, 69));
        openXlsxButton.setForeground(Color.WHITE);
        openXlsxButton.setFocusPainted(false);
        openXlsxButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        openXlsxButton.setToolTipText("Ouvre la 2ème fenêtre pour remplir le formulaire 2 depuis un fichier .xlsx et enregistrer les alertes");
        openXlsxButton.addActionListener(e -> openXlsxBatchWindow());
        buttonPanel.add(openXlsxButton);

        inspectCookiesButton = new JButton("Inspecter les Cookies");
        inspectCookiesButton.setFont(new Font("SansSerif", Font.PLAIN, 12));
        inspectCookiesButton.setToolTipText("Afficher et copier les cookies de session capturés (JSESSIONID, cookiesession1, SID...)");
        inspectCookiesButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        inspectCookiesButton.addActionListener(e -> showCookieInspectorDialog());
        buttonPanel.add(inspectCookiesButton);

        clearLogsButton = new JButton("Effacer la console");
        clearLogsButton.setFont(new Font("SansSerif", Font.PLAIN, 12));
        clearLogsButton.addActionListener(e -> logArea.setText(""));
        buttonPanel.add(clearLogsButton);

        gbc.gridx = 1;
        gbc.gridy = 5;
        gbc.insets = new Insets(10, 6, 4, 6);
        form.add(buttonPanel, gbc);

        // Allow pressing Enter in password field to trigger login
        passwordField.addActionListener(e -> performLoginAction());

        return form;
    }

    private JPanel createLogPanel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);

        TitledBorder border = BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(new Color(200, 208, 220)),
                " Journal des requêtes HTTP & Réponses Serveur "
        );
        border.setTitleFont(new Font("SansSerif", Font.BOLD, 12));
        panel.setBorder(border);

        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        logArea.setBackground(new Color(25, 29, 36));
        logArea.setForeground(new Color(220, 230, 242));
        logArea.setCaretColor(Color.WHITE);
        logArea.setMargin(new Insets(8, 10, 8, 10));

        JScrollPane scrollPane = new JScrollPane(logArea);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_ALWAYS);
        panel.add(scrollPane, BorderLayout.CENTER);

        appendLog("Prêt. Cliquez sur 'Ouvrir une session' pour envoyer la requête HTTP vers " + LOGIN_URL);
        appendLog("Destination post-authentification: " + TARGET_REPERTOIRE_URL);

        return panel;
    }

    private JPanel createFooterPanel() {
        JPanel footer = new JPanel(new BorderLayout(10, 4));
        footer.setOpaque(false);

        statusLabel = new JLabel("Statut: Prêt");
        statusLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        statusLabel.setForeground(new Color(70, 80, 95));

        progressBar = new JProgressBar();
        progressBar.setPreferredSize(new Dimension(160, 16));
        progressBar.setVisible(false);

        footer.add(statusLabel, BorderLayout.WEST);
        footer.add(progressBar, BorderLayout.EAST);

        return footer;
    }

    private void appendLog(String message) {
        SwingUtilities.invokeLater(() -> {
            String timestamp = LocalDateTime.now().format(TIME_FORMAT);
            logArea.append("[" + timestamp + "] " + message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    /**
     * Executes the exact HTTP POST authentication sequence in a background worker thread.
     */
    private void performLoginAction() {
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());

        if (username.isEmpty() || password.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Veuillez saisir votre nom d'utilisateur et votre mot de passe.",
                    "Champs requis",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        // Disable button and show progress indicator
        loginButton.setEnabled(false);
        progressBar.setVisible(true);
        progressBar.setIndeterminate(true);
        statusLabel.setText("Statut: Connexion en cours...");
        statusLabel.setForeground(new Color(24, 119, 242));

        // Run network operations in background thread to keep Swing GUI responsive
        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() {
                executeHttpRequest(username, password, rememberMeCheckbox.isSelected());
                return null;
            }

            @Override
            protected void done() {
                loginButton.setEnabled(true);
                progressBar.setVisible(false);
            }
        };
        worker.execute();
    }

    private void executeHttpRequest(String username, String password, boolean rememberMe) {
        try {
            // Ingestion des cookies personnalisés s'ils sont renseignés et activés
            String customCookies = (customCookiesField != null) ? customCookiesField.getText().trim() : "";
            boolean useCookies = (useCookiesCheckbox != null && useCookiesCheckbox.isSelected());
            if (!customCookies.isEmpty() && useCookies) {
                int imported = sessionCookieManager.ingestCookieHeader(customCookies);
                appendLog("Cookies personnalisés (" + imported + ") injectés pour la requête de connexion.");
                appendLog("Cookies actifs préparés : " + sessionCookieManager.getCookieHeaderString());
            }

            appendLog("=================================================================");
            appendLog("ÉTAPE 1: Envoi de la requête GET initiale vers Sidjilcom pour initialiser la session...");
            appendLog("URL: " + LOGIN_URL);

            // Step 1: Initial GET to obtain session cookies (JSESSIONID, cookiesession1, SID, etc.)
            // The website does not accept POST login first; it must first establish session cookies.
            HttpRequest.Builder getReqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(LOGIN_URL))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
                    .GET();

            // Inject baseline or custom cookies into the initial GET
            sessionCookieManager.applyToRequest(getReqBuilder);

            HttpRequest getReq = getReqBuilder.build();
            HttpResponse<byte[]> getResp = httpClient.send(getReq, HttpResponse.BodyHandlers.ofByteArray());
            appendLog("Réponse GET reçue (Code HTTP: " + getResp.statusCode() + "). Session initialisée.");

            // Ingest all Set-Cookie headers into our dedicated SessionCookieManager
            sessionCookieManager.ingestCookiesFromResponse(getResp);

            String getHtml = decodeResponseBody(getResp);

            // Log cookies obtained and recognized by server
            Map<String, String> cookies = sessionCookieManager.getAllCookies();
            appendLog("Cookies de session reconnus par le serveur (" + cookies.size() + ") :");
            for (Map.Entry<String, String> c : cookies.entrySet()) {
                appendLog("  • " + c.getKey() + " = " + c.getValue());
            }

            // Step 2: Extract dynamic Liferay action URL with p_auth token
            appendLog("-----------------------------------------------------------------");
            appendLog("ÉTAPE 2: Analyse du formulaire Liferay LoginPortlet...");
            
            String actionUrl = LOGIN_URL;
            Pattern actionPattern = Pattern.compile("<form[^>]+action=[\"']([^\"']+)[\"'][^>]+id=[\"']?[^\"'>]*loginForm", Pattern.CASE_INSENSITIVE);
            Matcher actionMatcher = actionPattern.matcher(getHtml);
            if (!actionMatcher.find()) {
                Pattern reversePattern = Pattern.compile("<form[^>]+id=[\"']?[^\"'>]*loginForm[^>]*action=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
                actionMatcher = reversePattern.matcher(getHtml);
            }
            if (!actionMatcher.find()) {
                // Fallback action finder
                Pattern fallbackPattern = Pattern.compile("action=[\"']([^\"']*LoginPortlet[^\"']*)[\"']", Pattern.CASE_INSENSITIVE);
                actionMatcher = fallbackPattern.matcher(getHtml);
            }

            if (actionMatcher.find()) {
                actionUrl = actionMatcher.group(1).replace("&amp;", "&");
                appendLog("URL d'action POST dynamique détectée :");
                appendLog("  -> " + actionUrl);
            } else {
                appendLog("Avertissement: Action spécifique non trouvée, utilisation de l'URL par défaut.");
            }

            // Extract dynamic formDate hidden field
            String formDate = "";
            Pattern formDatePattern = Pattern.compile("name=[\"'][^\"']*formDate[\"'][^>]*value=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
            Matcher formDateMatcher = formDatePattern.matcher(getHtml);
            if (formDateMatcher.find()) {
                formDate = formDateMatcher.group(1);
                appendLog("Jeton formDate extrait : " + formDate);
            }

            // Step 3: Build the exact POST parameters with redirect to repertoire-des-commercants
            appendLog("-----------------------------------------------------------------");
            appendLog("ÉTAPE 3: Préparation et envoi de la requête HTTP POST...");
            appendLog("Page de redirection cible : " + REDIRECT_PATH);

            Map<String, String> formParams = new HashMap<>();
            formParams.put("_com_liferay_login_web_portlet_LoginPortlet_formDate", formDate);
            formParams.put("_com_liferay_login_web_portlet_LoginPortlet_saveLastPath", "false");
            formParams.put("_com_liferay_login_web_portlet_LoginPortlet_redirect", REDIRECT_PATH);
            formParams.put("_com_liferay_login_web_portlet_LoginPortlet_doActionAfterLogin", "false");
            formParams.put("_com_liferay_login_web_portlet_LoginPortlet_login", username);
            formParams.put("_com_liferay_login_web_portlet_LoginPortlet_password", password);
            formParams.put("_com_liferay_login_web_portlet_LoginPortlet_rememberMe", String.valueOf(rememberMe));
            formParams.put("_com_liferay_login_web_portlet_LoginPortlet_checkboxNames", "rememberMe");

            String encodedPayload = buildFormDataString(formParams);

            HttpRequest.Builder postReqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(actionUrl))
                    .timeout(Duration.ofSeconds(20))
                    .header("User-Agent", USER_AGENT)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Referer", LOGIN_URL)
                    .header("Origin", "https://sidjilcom.cnrc.dz")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8");

            // Explicitement injecter la chaîne de cookies établie au GET préalable
            sessionCookieManager.applyToRequest(postReqBuilder);

            HttpRequest postReq = postReqBuilder
                    .POST(HttpRequest.BodyPublishers.ofString(encodedPayload, StandardCharsets.UTF_8))
                    .build();

            appendLog("Envoi de la requête POST vers: " + actionUrl);
            appendLog("Cookies de session transmis dans l'en-tête Cookie :");
            appendLog("  -> " + sessionCookieManager.getCookieHeaderString());

            HttpResponse<byte[]> postResp = httpClient.send(postReq, HttpResponse.BodyHandlers.ofByteArray());
            int statusCode = postResp.statusCode();
            String postBody = decodeResponseBody(postResp);
            appendLog("Réponse POST reçue avec code HTTP: " + statusCode + " (Longueur corps: " + (postBody != null ? postBody.length() : 0) + " octets)");
            appendLog("• Note: Le serveur ne renvoie aucun corps HTML directement sur le POST (302 Found, Content-Length: 0).");
            appendLog("• Le site redirige vers un nouveau formulaire avec cookies de session mis à jour.");

            // Ingestion immédiate des nouveaux cookies retournés (Set-Cookie) sur la réponse POST (ex: nouveau SID)
            sessionCookieManager.ingestCookiesFromResponse(postResp);

            // Step 4: Traitement précis de la réponse (Gestion Liferay PRG 302 vs 200)
            appendLog("-----------------------------------------------------------------");
            appendLog("ÉTAPE 4: Analyse du code HTTP et chargement du corps HTML via redirection...");

            String location = postResp.headers().firstValue("Location").orElse(null);

            if (statusCode == 301 || statusCode == 302 || statusCode == 303 || statusCode == 307 || statusCode == 308) {
                appendLog("Redirection HTTP " + statusCode + " détectée (protocole standard Liferay Post-Redirect-Get).");
                appendLog("En-tête Location reçu : " + (location != null ? location : "(aucun en-tête Location)"));

                if (location != null && !location.trim().isEmpty()) {
                    String initialRedirectUrl = location.startsWith("http")
                            ? location
                            : ("https://sidjilcom.cnrc.dz" + (location.startsWith("/") ? "" : "/") + location);

                    // Suivre la chaîne de redirections (jusqu'à obtenir la page avec corps HTML HTTP 200)
                    String currentUrl = initialRedirectUrl;
                    HttpResponse<byte[]> finalResp = null;
                    String redirectHtml = "";
                    int hop = 0;
                    final int MAX_HOPS = 6;

                    while (hop < MAX_HOPS) {
                        hop++;
                        appendLog("Suivi redirection étape " + hop + " : GET vers " + currentUrl);
                        HttpRequest.Builder hopReqBuilder = HttpRequest.newBuilder()
                                .uri(URI.create(currentUrl))
                                .timeout(Duration.ofSeconds(15))
                                .header("User-Agent", USER_AGENT)
                                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                                .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
                                .GET();
                        sessionCookieManager.applyToRequest(hopReqBuilder);

                        finalResp = httpClient.send(hopReqBuilder.build(), HttpResponse.BodyHandlers.ofByteArray());
                        sessionCookieManager.ingestCookiesFromResponse(finalResp);

                        int hopCode = finalResp.statusCode();
                        redirectHtml = decodeResponseBody(finalResp);
                        int bodyLength = redirectHtml.length();

                        appendLog("  -> Réponse étape " + hop + " (Code HTTP: " + hopCode + ", Longueur corps HTML: " + bodyLength + " octets)");

                        // Si le serveur renvoie un autre code 30x (redirection chaînée Liferay)
                        if (hopCode == 301 || hopCode == 302 || hopCode == 303 || hopCode == 307 || hopCode == 308) {
                            String nextLocation = finalResp.headers().firstValue("Location").orElse(null);
                            if (nextLocation != null && !nextLocation.trim().isEmpty()) {
                                currentUrl = nextLocation.startsWith("http")
                                        ? nextLocation
                                        : ("https://sidjilcom.cnrc.dz" + (nextLocation.startsWith("/") ? "" : "/") + nextLocation);
                                appendLog("  -> Nouvelle redirection détectée vers : " + currentUrl);
                                continue;
                            }
                        }

                        // Page finale atteinte (Code HTTP 200)
                        break;
                    }

                    appendLog("Page après redirection chargée avec succès (Code HTTP: " + (finalResp != null ? finalResp.statusCode() : "N/A") + ", Corps HTML: " + redirectHtml.length() + " octets).");
                    String errorMessage = extractErrorMessage(redirectHtml);

                    // Détection : échec vs succès
                    boolean isLoginPage = currentUrl.contains("/login") || currentUrl.contains("saveLastPath") || currentUrl.contains("LoginPortlet");
                    boolean isProtectedArea = currentUrl.contains("repertoire-des-commercants") || currentUrl.contains("/group/") || redirectHtml.contains("p_p_id_com_liferay_product_navigation_user_personal_bar");

                    if (errorMessage != null || (isLoginPage && !isProtectedArea)) {
                        String displayErr = (errorMessage != null && !errorMessage.isEmpty())
                                ? errorMessage
                                : "Échec d'authentification. Veuillez vérifier votre identifiant et mot de passe.";
                        appendLog("=================================================================");
                        appendLog("RÉSULTAT : ÉCHEC D'AUTHENTIFICATION");
                        appendLog("  • Le serveur Sidjilcom a rejeté vos identifiants.");
                        appendLog("  • Message d'erreur renvoyé par Liferay : \"" + displayErr + "\"");
                        appendLog("  • Explication 302 : Liferay renvoie un code 302 pour vous rediriger vers la page de login afin d'afficher le message d'erreur.");
                        appendLog("  • Cookies actuels en mémoire : " + sessionCookieManager.getAllCookies().size() + " (session non connectée).");
                        appendLog("=================================================================");
                        updateStatus("Échec d'authentification (" + displayErr + ")", new Color(200, 30, 30));
                    } else {
                        appendLog("=================================================================");
                        appendLog("RÉSULTAT : SUCCÈS D'AUTHENTIFICATION !");
                        appendLog("  • Redirection 302 vers l'espace authentifié validée : " + currentUrl);
                        appendLog("  • Session Liferay active confirmée.");
                        appendLog("  • Total cookies de session active : " + sessionCookieManager.getAllCookies().size());
                        appendLog("  • Vous pouvez maintenant utiliser la 2ème Fenêtre (Traitement Excel XLSX).");
                        appendLog("=================================================================");
                        updateStatus("Succès: Authentifié (Session active)", new Color(20, 140, 50));

                        // Exécuter l'enchaînement : GET Recherche -> Réponse -> GET Recherche PP
                        executeRechercheThenRecherchePPFlow();
                    }
                } else {
                    appendLog("Avertissement: Réponse 302 reçue sans en-tête Location.");
                    updateStatus("302 sans Location", new Color(220, 120, 20));
                    executeRechercheThenRecherchePPFlow();
                }
            } else if (statusCode == 200) {
                String errorMessage = extractErrorMessage(postBody);
                if (errorMessage != null) {
                    appendLog("ÉCHEC: " + errorMessage);
                    updateStatus("Erreur: " + errorMessage, new Color(200, 30, 30));
                } else if (postBody.contains("p_p_id_com_liferay_product_navigation_user_personal_bar") || postBody.contains("Recherche Commerçant")) {
                    appendLog("SUCCÈS: Authentification réussie (Code HTTP 200) ! Session ouverte.");
                    updateStatus("Succès: Authentifié", new Color(20, 140, 50));
                } else {
                    appendLog("Réponse 200 reçue. Longueur HTML: " + postBody.length() + " octets.");
                    updateStatus("Requête exécutée (Code 200)", new Color(70, 80, 95));
                }
                executeRechercheThenRecherchePPFlow();
            } else {
                appendLog("Code HTTP inattendu reçu: " + statusCode);
                updateStatus("Code HTTP: " + statusCode, new Color(200, 30, 30));
                executeRechercheThenRecherchePPFlow();
            }
            appendLog("=================================================================\n");

        } catch (Exception ex) {
            appendLog("ERREUR DE CONNEXION : " + ex.getMessage());
            updateStatus("Erreur réseau: " + ex.getClass().getSimpleName(), new Color(200, 30, 30));
            ex.printStackTrace();
        }
    }

    /**
     * Séquence ordonnée :
     * 1. Exécute la requête GET "Recherche" vers TARGET_REPERTOIRE_URL.
     * 2. APRÈS réception de la réponse de la requête GET Recherche,
     *    exécute la requête GET vers TARGET_RECHERCHE_PP_URL (recherchePP.jsp).
     */
    public void executeRechercheThenRecherchePPFlow() {
        // Étape 5 : Requête GET "Recherche"
        loadTargetRepertoirePage();

        // Étape 6 : Déclenchée APRÈS réception de la réponse de la requête GET Recherche
        loadTargetRecherchePPPage();
    }

    public String loadTargetRepertoirePage() {
        appendLog("-----------------------------------------------------------------");
        appendLog("ÉTAPE 5 : Envoi de la requête GET 'Recherche'...");
        appendLog("URL: " + TARGET_REPERTOIRE_URL);

        String currentUrl = TARGET_REPERTOIRE_URL;
        HttpResponse<byte[]> repResp = null;
        String repHtml = "";
        try {
            int repHop = 0;
            while (repHop < 5) {
                repHop++;
                appendLog("  -> [Recherche] Saut " + repHop + " : Envoi GET vers " + currentUrl);
                HttpRequest.Builder repReqBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(currentUrl))
                        .timeout(Duration.ofSeconds(15))
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
                        .header("Referer", LOGIN_URL)
                        .GET();
                sessionCookieManager.applyToRequest(repReqBuilder);

                repResp = httpClient.send(repReqBuilder.build(), HttpResponse.BodyHandlers.ofByteArray());
                sessionCookieManager.ingestCookiesFromResponse(repResp);
                repHtml = decodeResponseBody(repResp);

                int hopStatus = repResp.statusCode();
                appendLog("  -> [Recherche] Code HTTP " + hopStatus + ", Longueur corps: " + repHtml.length() + " octets");

                if (hopStatus == 301 || hopStatus == 302 || hopStatus == 303 || hopStatus == 307 || hopStatus == 308) {
                    String next = repResp.headers().firstValue("Location").orElse(null);
                    if (next != null && !next.trim().isEmpty()) {
                        currentUrl = next.startsWith("http") ? next : ("https://sidjilcom.cnrc.dz" + (next.startsWith("/") ? "" : "/") + next);
                        appendLog("  -> [Recherche] Suivi de redirection (" + hopStatus + ") vers: " + currentUrl);
                        continue;
                    }
                }
                break;
            }

            int finalStatus = (repResp != null) ? repResp.statusCode() : 0;
            appendLog("RÉPONSE REÇUE pour la requête GET 'Recherche' (Code HTTP: " + finalStatus + ", Longueur: " + repHtml.length() + " octets).");
            return repHtml;
        } catch (Exception ex) {
            appendLog("Erreur requête Recherche: " + ex.getMessage());
            return "";
        }
    }

    public String loadTargetRecherchePPPage() {
        appendLog("-----------------------------------------------------------------");
        appendLog("ÉTAPE 6 : Récupération de la page cible Recherche PP (recherchePP.jsp) après réception de la réponse de Recherche...");
        appendLog("URL: " + TARGET_RECHERCHE_PP_URL);

        String currentUrl = TARGET_RECHERCHE_PP_URL;
        HttpResponse<byte[]> repResp = null;
        String repHtml = "";
        try {
            int repHop = 0;
            while (repHop < 5) {
                repHop++;
                appendLog("  -> [Recherche PP] Saut " + repHop + " : Envoi GET vers " + currentUrl);
                HttpRequest.Builder repReqBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(currentUrl))
                        .timeout(Duration.ofSeconds(15))
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
                        .header("Referer", TARGET_REPERTOIRE_URL) // Referer explicite vers la page Recherche
                        .GET();
                sessionCookieManager.applyToRequest(repReqBuilder);

                repResp = httpClient.send(repReqBuilder.build(), HttpResponse.BodyHandlers.ofByteArray());
                sessionCookieManager.ingestCookiesFromResponse(repResp);
                repHtml = decodeResponseBody(repResp);

                int hopStatus = repResp.statusCode();
                appendLog("  -> [Recherche PP] Code HTTP " + hopStatus + ", Longueur corps: " + repHtml.length() + " octets");

                if (hopStatus == 301 || hopStatus == 302 || hopStatus == 303 || hopStatus == 307 || hopStatus == 308) {
                    String next = repResp.headers().firstValue("Location").orElse(null);
                    if (next != null && !next.trim().isEmpty()) {
                        currentUrl = next.startsWith("http") ? next : ("https://sidjilcom.cnrc.dz" + (next.startsWith("/") ? "" : "/") + next);
                        appendLog("  -> [Recherche PP] Suivi de redirection (" + hopStatus + ") vers: " + currentUrl);
                        continue;
                    }
                }
                break;
            }

            int finalStatus = (repResp != null) ? repResp.statusCode() : 0;
            appendLog("RÉPONSE REÇUE pour Recherche Personne Physique (Code HTTP: " + finalStatus + ", Longueur corps: " + repHtml.length() + " octets).");

            if (repHtml.contains("recherchePP") || repHtml.contains("yxIgukiX3JGK")) {
                appendLog("SUCCÈS : Page 'recherchePP.jsp' (Portlet Recherche Personne Physique) confirmée présente !");
                inspectAndLogFormFields(repHtml);
            } else if (finalStatus == 200 && (repHtml.contains("Recherche Commerçant") || repHtml.contains("form"))) {
                appendLog("Page Répertoire / Recherche chargée avec succès.");
                inspectAndLogFormFields(repHtml);
            } else if (finalStatus == 302 || currentUrl.contains("login")) {
                appendLog("Note : Redirection d'authentification vers la page de connexion.");
            }
            return repHtml;
        } catch (Exception ex) {
            appendLog("Info chargement Recherche PP : " + ex.getMessage());
            return "";
        }
    }

    private void inspectAndLogFormFields(String html) {
        if (html == null || html.isEmpty()) return;
        Pattern inputPattern = Pattern.compile("<input([^>]*)>", Pattern.CASE_INSENSITIVE);
        Matcher matcher = inputPattern.matcher(html);
        List<String> names = new ArrayList<>();
        while (matcher.find() && names.size() < 12) {
            String tag = matcher.group(1);
            Matcher nameMatcher = Pattern.compile("name=[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE).matcher(tag);
            if (nameMatcher.find()) {
                String name = nameMatcher.group(1);
                if (!name.isEmpty() && !names.contains(name) && !name.contains("password")) {
                    names.add(name);
                }
            }
        }
        if (!names.isEmpty()) {
            appendLog("Champs de recherche détectés sur la page (" + names.size() + ") :");
            for (String n : names) {
                appendLog("  • " + n);
            }
        }
    }
/*
    private void loadTargetRepertoirePage() {
        loadTargetRecherchePPPage();
    }
*/
    private void openRepertoireInBrowser() {
        appendLog("-----------------------------------------------------------------");
        appendLog("OUVERTURE DU NAVIGATEUR SYSTÈME :");
        appendLog("URL: " + TARGET_REPERTOIRE_URL);
        appendLog("INFORMATION IMPORTANTE SUR LES COOKIES DU NAVIGATEUR :");
        appendLog("  • Les cookies de session Java ci-dessus sont gérés indépendamment par cette application.");
        appendLog("  • Votre navigateur externe (Chrome / Edge / Firefox) possède un bac à sable de cookies séparé.");
        appendLog("  • Si Chrome affiche la page de connexion, connectez-vous directement dans Chrome, OU");
        appendLog("    cliquez sur 'Inspecter les Cookies' pour copier la chaîne de cookies et l'injecter dans DevTools.");
        appendLog("  • Pour les recherches et traitements Excel automatisés, utilisez la 2ème fenêtre qui dispose déjà de la session authentifiée.");

        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            try {
                Desktop.getDesktop().browse(URI.create(TARGET_REPERTOIRE_URL));
                appendLog("Navigateur système lancé.");
            } catch (Exception ex) {
                appendLog("Impossible de lancer le navigateur automatiquement: " + ex.getMessage());
            }
        } else {
            appendLog("Accédez manuellement à la page dans votre navigateur: " + TARGET_REPERTOIRE_URL);
        }
    }

    /**
     * Affiche un dialogue moderne pour inspecter et copier tous les cookies de session.
     */
    private void showCookieInspectorDialog() {
        JDialog dialog = new JDialog(this, "Inspecteur des Cookies de Session Sidjilcom", true);
        dialog.setSize(680, 500);
        dialog.setLocationRelativeTo(this);

        JPanel panel = new JPanel(new BorderLayout(12, 12));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));

        JLabel title = new JLabel("Cookies de Session Sidjilcom Capturés (" + sessionCookieManager.getAllCookies().size() + ")");
        title.setFont(new Font("SansSerif", Font.BOLD, 15));
        title.setForeground(new Color(24, 43, 73));
        panel.add(title, BorderLayout.NORTH);

        JTextArea reportArea = new JTextArea();
        reportArea.setEditable(false);
        reportArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        reportArea.setText(sessionCookieManager.getDetailedCookieReport() + "\n\n"
                + "============================================================\n"
                + "En-tête HTTP 'Cookie' complet (prêt pour cURL ou DevTools) :\n"
                + "============================================================\n"
                + (sessionCookieManager.getCookieHeaderString().isEmpty() ? "(aucun cookie capturé pour le moment)" : sessionCookieManager.getCookieHeaderString()));
        reportArea.setCaretPosition(0);

        JScrollPane scrollPane = new JScrollPane(reportArea);
        panel.add(scrollPane, BorderLayout.CENTER);

        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));

        JButton copyBtn = new JButton("Copier la chaîne de Cookies");
        copyBtn.setFont(new Font("SansSerif", Font.BOLD, 12));
        copyBtn.setBackground(new Color(24, 119, 242));
        copyBtn.setForeground(Color.WHITE);
        copyBtn.setFocusPainted(false);
        copyBtn.setCursor(new Cursor(Cursor.HAND_CURSOR));
        copyBtn.addActionListener(e -> {
            String cookieStr = sessionCookieManager.getCookieHeaderString();
            if (cookieStr != null && !cookieStr.isEmpty()) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(cookieStr), null);
                JOptionPane.showMessageDialog(dialog, "Cookies copiés dans le presse-papier avec succès !", "Succès", JOptionPane.INFORMATION_MESSAGE);
            } else {
                JOptionPane.showMessageDialog(dialog, "Aucun cookie à copier.", "Information", JOptionPane.WARNING_MESSAGE);
            }
        });

        JButton closeBtn = new JButton("Fermer");
        closeBtn.setFont(new Font("SansSerif", Font.PLAIN, 12));
        closeBtn.addActionListener(e -> dialog.dispose());

        btnPanel.add(copyBtn);
        btnPanel.add(closeBtn);
        panel.add(btnPanel, BorderLayout.SOUTH);

        dialog.setContentPane(panel);
        dialog.setVisible(true);
    }

    private String extractErrorMessage(String html) {
        // Search through all alert divisions to find the actual text message
        Pattern p = Pattern.compile("<div[^>]*class=[\"'][^\"']*(?:alert|portlet-msg)[^\"']*[\"'][^>]*>(.*?)</div>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Matcher m = p.matcher(html);
        while (m.find()) {
            String candidate = m.group(1).replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
            if (!candidate.isEmpty() && !candidate.equalsIgnoreCase("Fin")) {
                if (candidate.startsWith("Fin ")) {
                    candidate = candidate.substring(4).trim();
                }
                return candidate;
            }
        }
        return null;
    }

    private static String buildFormDataString(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (sb.length() > 0) {
                sb.append("&");
            }
            sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8));
            sb.append("=");
            sb.append(URLEncoder.encode(entry.getValue() != null ? entry.getValue() : "", StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private void updateStatus(String text, Color color) {
        SwingUtilities.invokeLater(() -> {
            statusLabel.setText("Statut: " + text);
            statusLabel.setForeground(color);
        });
    }

    private void pasteCookiesFromClipboard() {
        try {
            java.awt.datatransfer.Transferable t = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
            if (t != null && t.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                String text = (String) t.getTransferData(DataFlavor.stringFlavor);
                if (text != null && !text.trim().isEmpty()) {
                    customCookiesField.setText(text.trim());
                    int count = sessionCookieManager.ingestCookieHeader(text.trim());
                    appendLog("Cookies collés depuis le presse-papier (" + count + " cookies détectés) :");
                    appendLog("  -> " + sessionCookieManager.getCookieHeaderString());
                    updateStatus("Cookies chargés (" + count + ")", new Color(40, 167, 69));
                } else {
                    JOptionPane.showMessageDialog(this, "Le presse-papier est vide.", "Information", JOptionPane.INFORMATION_MESSAGE);
                }
            }
        } catch (Exception ex) {
            appendLog("Erreur lors de la lecture du presse-papier : " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Impossible de lire le presse-papier: " + ex.getMessage(), "Erreur", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void testDirectCookieAuthentication() {
        String cookiesText = customCookiesField.getText().trim();
        if (cookiesText.isEmpty() && sessionCookieManager.getAllCookies().isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    "Veuillez coller ou saisir une chaîne de cookies (ex: COOKIE_SUPPORT=true; JSESSIONID=...; cookiesession1=...; SID=...)",
                    "Cookies requis", JOptionPane.WARNING_MESSAGE);
            return;
        }

        if (!cookiesText.isEmpty()) {
            sessionCookieManager.ingestCookieHeader(cookiesText);
        }

        appendLog("-----------------------------------------------------------------");
        appendLog("TEST DE SESSION DIRECTE AVEC COOKIES...");
        appendLog("URL cible: " + TARGET_REPERTOIRE_URL);
        appendLog("Cookies transmis: " + sessionCookieManager.getCookieHeaderString());

        progressBar.setVisible(true);
        progressBar.setIndeterminate(true);
        updateStatus("Test des cookies...", new Color(24, 119, 242));

        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            private int code;
            private String location;
            private boolean success = false;

            @Override
            protected Void doInBackground() {
                try {
                    HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                            .uri(URI.create(TARGET_REPERTOIRE_URL))
                            .timeout(Duration.ofSeconds(15))
                            .header("User-Agent", USER_AGENT)
                            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                            .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
                            .GET();

                    sessionCookieManager.applyToRequest(reqBuilder);

                    HttpResponse<String> resp = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                    code = resp.statusCode();
                    location = resp.headers().firstValue("Location").orElse(null);

                    sessionCookieManager.ingestCookiesFromResponse(resp);

                    if (code == 200) {
                        String body = resp.body();
                        // Vérifier si la page contient un formulaire de login
                        if (body.contains("loginForm") || body.contains("LoginPortlet") || (body.contains("Connexion") && !body.contains("repertoire-des-commercants"))) {
                            success = false;
                        } else {
                            success = true;
                        }
                    } else if (code == 302 || code == 301) {
                        success = (location != null && !location.contains("login"));
                    }
                } catch (Exception ex) {
                    appendLog("Erreur lors du test de session: " + ex.getMessage());
                }
                return null;
            }

            @Override
            protected void done() {
                progressBar.setVisible(false);
                if (success) {
                    appendLog("SUCCÈS: Les cookies sont valides et autorisés !");
                    appendLog("Accès direct confirmé au Répertoire des Commerçants (Code HTTP " + code + ")");
                    updateStatus("Cookies valides - Session active !", new Color(40, 167, 69));
                    openRepertoireButton.setEnabled(true);
                    openXlsxButton.setEnabled(true);
                    inspectCookiesButton.setEnabled(true);
                    JOptionPane.showMessageDialog(SidjilcomLoginApp.this,
                            "Session validée avec succès grâce aux cookies !\nVous pouvez maintenant utiliser la 2ème fenêtre Excel ou ouvrir le répertoire.",
                            "Authentification Réussie", JOptionPane.INFORMATION_MESSAGE);
                } else {
                    appendLog("ÉCHEC: Les cookies fournis n'ont pas permis d'accéder au répertoire (Code HTTP " + code + ").");
                    if (location != null) appendLog("Redirection vers: " + location);
                    appendLog("Conseil: Assurez-vous d'avoir copié tous les cookies depuis votre navigateur (JSESSIONID, cookiesession1, SID, etc.).");
                    updateStatus("Cookies expirés ou non autorisés", new Color(220, 53, 69));
                    JOptionPane.showMessageDialog(SidjilcomLoginApp.this,
                            "Les cookies n'ont pas permis d'accéder à la session (redirection vers login ou code " + code + ").\nVérifiez que la session dans votre navigateur est encore active.",
                            "Échec Authentification Cookies", JOptionPane.WARNING_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    /**
     * Ouvre la deuxième fenêtre de traitement automatique des fichiers Excel (.xlsx).
     */
    private void openXlsxBatchWindow() {
        if (xlsxWindow == null || !xlsxWindow.isDisplayable()) {
            xlsxWindow = new XlsxFormBatchWindow(this.httpClient, this.sessionCookieManager);
        }
        xlsxWindow.setVisible(true);
        xlsxWindow.toFront();
        appendLog("Deuxième fenêtre (Traitement Formulaire XLSX) affichée avec les cookies de session synchronisés.");
    }

    /**
     * Application entry point.
     */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            SidjilcomLoginApp app = new SidjilcomLoginApp();
            app.setVisible(true);
        });
    }
}
