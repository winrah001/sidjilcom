package dz.cnrc.sidjilcom;

import dz.cnrc.sidjilcom.service.SidjilcomClient;
import dz.cnrc.sidjilcom.ui.LoginPanel;
import dz.cnrc.sidjilcom.ui.ManualSearchPanel;
import dz.cnrc.sidjilcom.ui.XlsxBatchPanel;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * Application principale Java AWT / Swing pour le portail Sidjilcom (CNRC).
 * 
 * Fonctionnalités complètes implémentées :
 * 1. Aller au site (https://sidjilcom.cnrc.dz/)
 * 2. Changer la langue (Français / Arabe)
 * 3. Aller à la page login
 * 4. Faire le login (avec cookies et redirections 302 PRG)
 * 5. Aller à la page de recherche (Répertoire des Commerçants)
 * 6. Sélectionner recherche personne physique (recherchePP.jsp)
 * 7. Remplir le formulaire N°2 et entamer la recherche (Nom, Prénom, Date de Naissance)
 * 8. Tester si le message "Erreur:il n'y a pas de résultat pour les critères sélectionnés." est affiché
 * 9. Visiter la page avec le bouton personne physique et entamer une nouvelle recherche
 * 10. Traitement par lot Excel XLSX avec mise à jour automatique de la 4ème colonne.
 */
public class SidjilcomApp extends JFrame {

    private final SidjilcomClient client;
    private JTabbedPane tabbedPane;
    private LoginPanel loginPanel;
    private ManualSearchPanel manualSearchPanel;
    private XlsxBatchPanel xlsxBatchPanel;

    public SidjilcomApp() {
        super("Sidjilcom CNRC — Recherche Personne Physique & Automatisation Excel");

        // Autoriser l'injection manuelle de l'en-tête Cookie
        System.setProperty("jdk.httpclient.allowRestrictedHeaders", "cookie,host");

        this.client = new SidjilcomClient();

        initUI();
    }

    private void initUI() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1100, 800);
        setMinimumSize(new Dimension(900, 650));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(new Color(245, 247, 250));

        // 1. Header Bar
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(new Color(17, 24, 39));
        header.setBorder(new EmptyBorder(12, 18, 12, 18));

        JPanel headerLeft = new JPanel(new GridLayout(2, 1, 2, 2));
        headerLeft.setOpaque(false);
        JLabel title = new JLabel("SIDJILCOM (CNRC) — AUTOMATE RECHERCHE PERSONNE PHYSIQUE");
        title.setFont(new Font("SansSerif", Font.BOLD, 15));
        title.setForeground(Color.WHITE);

        JLabel sub = new JLabel("Visite site • Langue • Login • Navigation recherchePP • Formulaire 2 • Détection Erreur • Batch Excel");
        sub.setFont(new Font("SansSerif", Font.PLAIN, 11));
        sub.setForeground(new Color(156, 163, 175));

        headerLeft.add(title);
        headerLeft.add(sub);
        header.add(headerLeft, BorderLayout.WEST);

        // Header Right: Action shortcuts
        JPanel headerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        headerRight.setOpaque(false);

        JButton autoFlowBtn = new JButton("⚡ Démarrage Rapide (Site → Login → PP)");
        autoFlowBtn.setFont(new Font("SansSerif", Font.BOLD, 11));
        autoFlowBtn.setBackground(new Color(37, 99, 235));
        autoFlowBtn.setForeground(Color.WHITE);
        autoFlowBtn.setFocusPainted(false);
        autoFlowBtn.addActionListener(e -> runQuickSequence());
        headerRight.add(autoFlowBtn);

        header.add(headerRight, BorderLayout.EAST);
        root.add(header, BorderLayout.NORTH);

        // 2. Tabbed Pane
        tabbedPane = new JTabbedPane();
        tabbedPane.setFont(new Font("SansSerif", Font.BOLD, 12));

        loginPanel = new LoginPanel(client);
        manualSearchPanel = new ManualSearchPanel(client);
        xlsxBatchPanel = new XlsxBatchPanel(client);

        tabbedPane.addTab("1. Connexion & Navigation Portlet", loginPanel);
        tabbedPane.addTab("2. Recherche Personne Physique (Unitaire)", manualSearchPanel);
        tabbedPane.addTab("3. Traitement Automatisé Excel (.xlsx)", xlsxBatchPanel);

        root.add(tabbedPane, BorderLayout.CENTER);

        // 3. Status Bar
        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBackground(new Color(235, 239, 245));
        statusBar.setBorder(new EmptyBorder(6, 14, 6, 14));

        JLabel statusText = new JLabel("Sidjilcom Client v2.0 • Prêt • Compatible Java 17+ / IntelliJ IDEA");
        statusText.setFont(new Font("SansSerif", Font.PLAIN, 11));
        statusText.setForeground(new Color(75, 85, 99));
        statusBar.add(statusText, BorderLayout.WEST);

        root.add(statusBar, BorderLayout.SOUTH);

        setContentPane(root);
    }

    /**
     * Enchaîne automatiquement la préparation protocolaire initiale :
     * 1. Aller au site
     * 2. Initialiser la langue
     * 3. Charger la page de login
     */
    private void runQuickSequence() {
        new SwingWorker<Void, String>() {
            @Override
            protected Void doInBackground() {
                client.visitSite();
                client.changeLanguage("fr_FR");
                client.goToLoginPage();
                return null;
            }

            @Override
            protected void done() {
                JOptionPane.showMessageDialog(SidjilcomApp.this,
                        "Initialisation terminée avec succès !\n" +
                                "1. Le site a été visité.\n" +
                                "2. La langue a été configurée (Français).\n" +
                                "3. La page de connexion a été chargée et les jetons sont prêts.\n\n" +
                                "Renseignez vos identifiants pour vous connecter ou passez à la recherche.",
                        "Initialisation Réussie", JOptionPane.INFORMATION_MESSAGE);
            }
        }.execute();
    }

    public static void main(String[] args) {
        // Appliquer le Look and Feel système pour une intégration native
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }

        SwingUtilities.invokeLater(() -> {
            SidjilcomApp app = new SidjilcomApp();
            app.setVisible(true);
        });
    }
}
