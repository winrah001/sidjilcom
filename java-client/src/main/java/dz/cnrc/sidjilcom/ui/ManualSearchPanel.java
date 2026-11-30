package dz.cnrc.sidjilcom.ui;

import dz.cnrc.sidjilcom.model.SearchResult;
import dz.cnrc.sidjilcom.service.SidjilcomClient;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * Panneau de test unitaire pour la recherche Personne Physique (Formulaire 2).
 * Permet de saisir Nom, Prénom, Date de Naissance, d'exécuter la recherche et d'analyser
 * si le message "Erreur:il n'y a pas de résultat pour les critères sélectionnés." est affiché.
 */
public class ManualSearchPanel extends JPanel {

    private final SidjilcomClient client;

    private JTextField nomField;
    private JTextField prenomField;
    private JTextField dateNaissanceField;
    private JButton searchButton;
    private JButton resetPageButton;
    private JLabel statusBadge;
    private JTextArea resultArea;

    public ManualSearchPanel(SidjilcomClient client) {
        super(new BorderLayout(12, 12));
        this.client = client;
        initUI();
    }

    private void initUI() {
        setBorder(new EmptyBorder(16, 16, 16, 16));
        setBackground(new Color(245, 247, 250));

        // Form Card
        JPanel card = new JPanel(new GridBagLayout());
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(210, 220, 235), 1),
                new EmptyBorder(16, 20, 16, 20)
        ));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        // Title
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        JLabel title = new JLabel("Formulaire N°2 : Recherche Personne Physique (recherchePP.jsp)");
        title.setFont(new Font("SansSerif", Font.BOLD, 15));
        title.setForeground(new Color(20, 35, 60));
        card.add(title, gbc);

        gbc.gridy = 1;
        JLabel desc = new JLabel("Saisissez les critères individuels pour tester la recherche et la détection du message d'alerte.");
        desc.setFont(new Font("SansSerif", Font.PLAIN, 12));
        desc.setForeground(new Color(100, 115, 130));
        card.add(desc, gbc);

        gbc.gridwidth = 1;

        // Nom
        gbc.gridx = 0;
        gbc.gridy = 2;
        card.add(new JLabel("Nom (Entrée 1) :"), gbc);
        gbc.gridx = 1;
        nomField = new JTextField(20);
        nomField.setText("BENALIA");
        card.add(nomField, gbc);

        // Prénom
        gbc.gridx = 0;
        gbc.gridy = 3;
        card.add(new JLabel("Prénom (Entrée 2) :"), gbc);
        gbc.gridx = 1;
        prenomField = new JTextField(20);
        prenomField.setText("MOHAMED");
        card.add(prenomField, gbc);

        // Date de Naissance
        gbc.gridx = 0;
        gbc.gridy = 4;
        card.add(new JLabel("Date de Naissance (Entrée 3 - JJ/MM/AAAA) :"), gbc);
        gbc.gridx = 1;
        dateNaissanceField = new JTextField(20);
        dateNaissanceField.setText("12/04/1980");
        card.add(dateNaissanceField, gbc);

        // Buttons
        gbc.gridx = 0;
        gbc.gridy = 5;
        gbc.gridwidth = 2;
        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        btnPanel.setOpaque(false);

        searchButton = new JButton("🔍 Entamer la Recherche (Formulaire 2)");
        searchButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        searchButton.setBackground(new Color(24, 119, 242));
        searchButton.setForeground(Color.WHITE);
        searchButton.setFocusPainted(false);
        searchButton.addActionListener(e -> executeSearch());
        btnPanel.add(searchButton);

        resetPageButton = new JButton("🔄 Visiter la page Personne Physique (Reset)");
        resetPageButton.setFont(new Font("SansSerif", Font.PLAIN, 12));
        resetPageButton.addActionListener(e -> resetPage());
        btnPanel.add(resetPageButton);

        card.add(btnPanel, gbc);

        add(card, BorderLayout.NORTH);

        // Result Card
        JPanel resultCard = new JPanel(new BorderLayout(8, 8));
        resultCard.setBackground(Color.WHITE);
        resultCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(210, 220, 235), 1),
                new EmptyBorder(14, 16, 14, 16)
        ));

        JPanel resultHeader = new JPanel(new BorderLayout());
        resultHeader.setOpaque(false);
        JLabel rTitle = new JLabel("Résultat & Diagnostic du Message :");
        rTitle.setFont(new Font("SansSerif", Font.BOLD, 13));
        statusBadge = new JLabel("En attente de recherche");
        statusBadge.setFont(new Font("SansSerif", Font.BOLD, 11));
        statusBadge.setForeground(new Color(100, 110, 125));
        resultHeader.add(rTitle, BorderLayout.WEST);
        resultHeader.add(statusBadge, BorderLayout.EAST);
        resultCard.add(resultHeader, BorderLayout.NORTH);

        resultArea = new JTextArea(10, 40);
        resultArea.setEditable(false);
        resultArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        resultArea.setBackground(new Color(248, 250, 253));
        resultArea.setText("Remplissez les champs ci-dessus et cliquez sur 'Entamer la Recherche'.\nL'application testera automatiquement la présence de :\n\"Erreur:il n'y a pas de résultat pour les critères sélectionnés.\"");
        resultCard.add(new JScrollPane(resultArea), BorderLayout.CENTER);

        add(resultCard, BorderLayout.CENTER);
    }

    private void executeSearch() {
        String nom = nomField.getText().trim();
        String prenom = prenomField.getText().trim();
        String date = dateNaissanceField.getText().trim();

        searchButton.setEnabled(false);
        statusBadge.setText("Recherche HTTP en cours...");
        statusBadge.setForeground(new Color(24, 119, 242));
        resultArea.setText("Envoi de la requête au Formulaire N°2...\nPatientez...");

        new SwingWorker<SearchResult, Void>() {
            @Override
            protected SearchResult doInBackground() {
                return client.searchPersonnePhysique2(nom, prenom, date);
            }

            @Override
            protected void done() {
                searchButton.setEnabled(true);
                try {
                    SearchResult res = get();
                    if (res.isNoResultFound()) {
                        statusBadge.setText("Aucun résultat détecté (Message d'erreur confirmé)");
                        statusBadge.setForeground(new Color(180, 83, 9));
                        resultArea.setText("MESSAGE DU PORTAIL CONFIRMÉ :\n" +
                                "------------------------------------------------------------\n" +
                                res.getFormattedResult() + "\n\n" +
                                "Détails techniques :\n" +
                                " • Code HTTP retourné : " + res.getStatusCode() + "\n" +
                                " • Alerte extraite    : " + res.getAlertText() + "\n" +
                                " • Diagnostic         : La chaîne '" + SearchResult.EXACT_NO_RESULT_MESSAGE + "' a bien été identifiée.");
                    } else if (res.isSuccess()) {
                        statusBadge.setText("Commerçant trouvé !");
                        statusBadge.setForeground(new Color(20, 140, 50));
                        resultArea.setText("RÉSULTAT TROUVÉ :\n" +
                                "------------------------------------------------------------\n" +
                                res.getFormattedResult() + "\n\n" +
                                "Détails : " + res.getDetails());
                    } else {
                        statusBadge.setText("Erreur réseau / session");
                        statusBadge.setForeground(new Color(200, 30, 30));
                        resultArea.setText("Erreur : " + res.getFormattedResult());
                    }
                } catch (Exception ex) {
                    statusBadge.setText("Exception");
                    resultArea.setText("Erreur: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void resetPage() {
        resetPageButton.setEnabled(false);
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return client.resetAndReturnToRecherchePP();
            }

            @Override
            protected void done() {
                resetPageButton.setEnabled(true);
                statusBadge.setText("Page Personne Physique rechargée (Prêt)");
                statusBadge.setForeground(new Color(20, 140, 50));
                resultArea.setText("Page de formulaire 'recherchePP.jsp' réinitialisée.\nVous pouvez entamer une nouvelle recherche.");
            }
        }.execute();
    }
}
