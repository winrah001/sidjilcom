package dz.cnrc.sidjilcom.ui;

import dz.cnrc.sidjilcom.service.SidjilcomClient;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * Panneau d'authentification et d'orchestration protocolaire.
 * Permet d'exécuter les étapes 1 à 6 de la spécification :
 * 1. Aller au site
 * 2. Changer la langue (Français / Arabe)
 * 3. Aller à la page login
 * 4. Faire le login
 * 5. Aller à la page de recherche (Répertoire)
 * 6. Sélectionner recherche personne physique (recherchePP.jsp)
 */
public class LoginPanel extends JPanel {

    private final SidjilcomClient client;

    private JTextField usernameField;
    private JPasswordField passwordField;
    private JCheckBox rememberMeCheckBox;
    private JComboBox<String> languageCombo;

    private JButton visitSiteButton;
    private JButton changeLangButton;
    private JButton openLoginButton;
    private JButton loginButton;
    private JButton goToRepertoireButton;
    private JButton selectPPButton;
    private JButton inspectCookiesButton;

    private JLabel sessionStatusLabel;
    private JTextArea logConsole;

    public LoginPanel(SidjilcomClient client) {
        super(new BorderLayout(12, 12));
        this.client = client;
        initUI();
    }

    private void initUI() {
        setBorder(new EmptyBorder(16, 16, 16, 16));
        setBackground(new Color(245, 247, 250));

        // Top Control Grid
        JPanel topGrid = new JPanel(new GridLayout(1, 2, 12, 12));
        topGrid.setOpaque(false);

        // 1. Credentials Card
        JPanel credCard = new JPanel(new GridBagLayout());
        credCard.setBackground(Color.WHITE);
        credCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(210, 220, 235), 1),
                new EmptyBorder(14, 16, 14, 16)
        ));

        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5, 5, 5, 5);
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0; g.gridy = 0; g.gridwidth = 2;
        JLabel cTitle = new JLabel("Connexion au Portail Sidjilcom (CNRC)");
        cTitle.setFont(new Font("SansSerif", Font.BOLD, 14));
        credCard.add(cTitle, g);

        g.gridwidth = 1;
        g.gridx = 0; g.gridy = 1;
        credCard.add(new JLabel("Identifiant / Email :"), g);
        g.gridx = 1;
        usernameField = new JTextField(16);
        usernameField.setText("");
        credCard.add(usernameField, g);

        g.gridx = 0; g.gridy = 2;
        credCard.add(new JLabel("Mot de passe :"), g);
        g.gridx = 1;
        passwordField = new JPasswordField(16);
        credCard.add(passwordField, g);

        g.gridx = 1; g.gridy = 3;
        rememberMeCheckBox = new JCheckBox("Se souvenir de moi (rememberMe)");
        rememberMeCheckBox.setSelected(true);
        rememberMeCheckBox.setOpaque(false);
        credCard.add(rememberMeCheckBox, g);

        g.gridx = 0; g.gridy = 4; g.gridwidth = 2;
        JPanel credBtnBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        credBtnBar.setOpaque(false);

        loginButton = new JButton("Se Connecter (Login)");
        loginButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        loginButton.setBackground(new Color(24, 119, 242));
        loginButton.setForeground(Color.WHITE);
        loginButton.addActionListener(e -> executeLogin());
        credBtnBar.add(loginButton);

        inspectCookiesButton = new JButton("Inspecter Cookies");
        inspectCookiesButton.setFont(new Font("SansSerif", Font.PLAIN, 12));
        inspectCookiesButton.addActionListener(e -> showCookieInspector());
        credBtnBar.add(inspectCookiesButton);

        credCard.add(credBtnBar, g);
        topGrid.add(credCard);

        // 2. Protocol Actions Card
        JPanel actionCard = new JPanel(new GridLayout(6, 1, 6, 6));
        actionCard.setBackground(Color.WHITE);
        actionCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(210, 220, 235), 1),
                new EmptyBorder(14, 16, 14, 16)
        ));

        JLabel aTitle = new JLabel("Actions Protocolaires Ordonnées :");
        aTitle.setFont(new Font("SansSerif", Font.BOLD, 14));
        actionCard.add(aTitle);

        // Language Bar
        JPanel langBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        langBar.setOpaque(false);
        langBar.add(new JLabel("Langue :"));
        languageCombo = new JComboBox<>(new String[]{"Français (fr_FR)", "Arabe (ar_SA)"});
        langBar.add(languageCombo);
        changeLangButton = new JButton("Changer Langue");
        changeLangButton.addActionListener(e -> executeChangeLanguage());
        langBar.add(changeLangButton);
        actionCard.add(langBar);

        // Step 1: Aller au site
        visitSiteButton = new JButton("1. Aller au site (Page d'accueil)");
        visitSiteButton.addActionListener(e -> executeVisitSite());
        actionCard.add(visitSiteButton);

        // Step 3: Aller a la page login
        openLoginButton = new JButton("3. Aller à la page Login (Préparer tokens)");
        openLoginButton.addActionListener(e -> executeGoToLogin());
        actionCard.add(openLoginButton);

        // Step 5: Aller a la page de recherche
        goToRepertoireButton = new JButton("5. Aller à la page Recherche (Répertoire)");
        goToRepertoireButton.addActionListener(e -> executeGoToRepertoire());
        actionCard.add(goToRepertoireButton);

        // Step 6: Sélectionner recherche personne physique
        selectPPButton = new JButton("6. Sélectionner Recherche Personne Physique (recherchePP.jsp)");
        selectPPButton.setFont(new Font("SansSerif", Font.BOLD, 11));
        selectPPButton.setBackground(new Color(124, 58, 237));
        selectPPButton.setForeground(Color.WHITE);
        selectPPButton.addActionListener(e -> executeSelectPP());
        actionCard.add(selectPPButton);

        topGrid.add(actionCard);
        add(topGrid, BorderLayout.NORTH);

        // Center / Bottom: Session Status & Log Console
        JPanel bottomPanel = new JPanel(new BorderLayout(6, 6));
        bottomPanel.setOpaque(false);

        JPanel statusPanel = new JPanel(new BorderLayout());
        statusPanel.setOpaque(false);
        sessionStatusLabel = new JLabel("État de la session : Prêt (Non connecté)");
        sessionStatusLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        sessionStatusLabel.setForeground(new Color(100, 115, 130));
        statusPanel.add(sessionStatusLabel, BorderLayout.WEST);
        bottomPanel.add(statusPanel, BorderLayout.NORTH);

        logConsole = new JTextArea(12, 40);
        logConsole.setEditable(false);
        logConsole.setFont(new Font("Monospaced", Font.PLAIN, 11));
        logConsole.setBackground(new Color(20, 24, 33));
        logConsole.setForeground(new Color(220, 230, 240));

        JScrollPane logScroll = new JScrollPane(logConsole);
        logScroll.setBorder(BorderFactory.createTitledBorder(" Journal des requêtes HTTP "));
        bottomPanel.add(logScroll, BorderLayout.CENTER);

        add(bottomPanel, BorderLayout.CENTER);

        // Relier le logListener du client
        client.setLogListener(this::appendLog);
    }

    public void appendLog(String msg) {
        SwingUtilities.invokeLater(() -> {
            logConsole.append(msg + "\n");
            logConsole.setCaretPosition(logConsole.getDocument().getLength());
        });
    }

    private void executeVisitSite() {
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return client.visitSite();
            }
            @Override
            protected void done() {
                sessionStatusLabel.setText("État de la session : Site visité, cookies de base initialisés");
                sessionStatusLabel.setForeground(new Color(20, 120, 40));
            }
        }.execute();
    }

    private void executeChangeLanguage() {
        String selected = (String) languageCombo.getSelectedItem();
        String code = (selected != null && selected.contains("ar_SA")) ? "ar_SA" : "fr_FR";
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return client.changeLanguage(code);
            }
            @Override
            protected void done() {
                sessionStatusLabel.setText("Langue active : " + code);
            }
        }.execute();
    }

    private void executeGoToLogin() {
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                return client.goToLoginPage();
            }
            @Override
            protected void done() {
                sessionStatusLabel.setText("Page de login chargée. Jetons prêts.");
            }
        }.execute();
    }

    private void executeLogin() {
        String user = usernameField.getText().trim();
        String pass = new String(passwordField.getPassword());
        boolean remember = rememberMeCheckBox.isSelected();

        if (user.isEmpty() || pass.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Veuillez renseigner un identifiant et un mot de passe.", "Champs requis", JOptionPane.WARNING_MESSAGE);
            return;
        }

        loginButton.setEnabled(false);
        sessionStatusLabel.setText("Authentification en cours...");
        sessionStatusLabel.setForeground(new Color(24, 119, 242));

        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return client.performLogin(user, pass, remember);
            }
            @Override
            protected void done() {
                loginButton.setEnabled(true);
                try {
                    boolean ok = get();
                    if (ok) {
                        sessionStatusLabel.setText("Authentifié avec succès (Session active)");
                        sessionStatusLabel.setForeground(new Color(20, 140, 50));
                    } else {
                        sessionStatusLabel.setText("Échec de connexion (Identifiants invalides)");
                        sessionStatusLabel.setForeground(new Color(200, 30, 30));
                    }
                } catch (Exception ex) {
                    sessionStatusLabel.setText("Erreur : " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void executeGoToRepertoire() {
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                return client.goToRepertoireRecherche();
            }
            @Override
            protected void done() {
                sessionStatusLabel.setText("Page de recherche Répertoire chargée.");
            }
        }.execute();
    }

    private void executeSelectPP() {
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                return client.selectRecherchePersonnePhysique();
            }
            @Override
            protected void done() {
                sessionStatusLabel.setText("Mode Recherche Personne Physique activé (recherchePP.jsp)");
                sessionStatusLabel.setForeground(new Color(124, 58, 237));
            }
        }.execute();
    }

    private void showCookieInspector() {
        new CookieInspectorDialog(SwingUtilities.getWindowAncestor(this), client.getCookieManager()).setVisible(true);
    }
}
