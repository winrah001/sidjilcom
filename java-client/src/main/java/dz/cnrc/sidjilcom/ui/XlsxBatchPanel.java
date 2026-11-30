package dz.cnrc.sidjilcom.ui;

import dz.cnrc.sidjilcom.model.SearchResult;
import dz.cnrc.sidjilcom.service.SidjilcomClient;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.awt.Color;
import java.awt.Font;

/**
 * Panneau AWT/Swing de traitement par lot depuis un fichier Excel (.xlsx).
 * 
 * Fonctionnalités :
 * 1. Ouvre un fichier .xlsx (Col 1: Nom, Col 2: Prénom, Col 3: Date de Naissance).
 * 2. Pour chaque ligne :
 *    - Soumet le formulaire N°2 (Personne Physique)
 *    - Teste si le message "Erreur:il n'y a pas de résultat pour les critères sélectionnés." est affiché
 *    - Écrit le résultat dans la 4ème colonne du fichier Excel
 *    - Réinitialise le portlet via la page Personne Physique pour la prochaine recherche.
 * 3. Enregistre le classeur .xlsx mis à jour.
 */
public class XlsxBatchPanel extends JPanel {

    private final SidjilcomClient client;

    // Excel state
    private File currentXlsxFile;
    private Workbook workbook;
    private Sheet sheet;

    // UI Components
    private JTextField filePathField;
    private JButton browseButton;
    private JButton createSampleButton;
    private JButton startBatchButton;
    private JButton stopBatchButton;
    private JButton saveButton;

    private JTable dataTable;
    private DefaultTableModel tableModel;
    private JProgressBar progressBar;
    private JLabel progressLabel;
    private JTextArea logArea;
    private JSpinner delaySpinner;

    private SwingWorker<Void, BatchUpdate> worker;
    private volatile boolean isRunning = false;

    public XlsxBatchPanel(SidjilcomClient client) {
        super(new BorderLayout(10, 10));
        this.client = client;
        initUI();
    }

    private void initUI() {
        setBorder(new EmptyBorder(12, 12, 12, 12));
        setBackground(new Color(245, 247, 250));

        // Top: File Selection Bar
        JPanel topPanel = new JPanel(new BorderLayout(8, 8));
        topPanel.setOpaque(false);

        JPanel fileBar = new JPanel(new BorderLayout(8, 8));
        fileBar.setOpaque(false);
        fileBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(210, 218, 230), 1),
                new EmptyBorder(8, 10, 8, 10)
        ));

        filePathField = new JTextField("Aucun fichier sélectionné. Cliquez sur 'Ouvrir fichier Excel (.xlsx)'...");
        filePathField.setEditable(false);
        filePathField.setBackground(new Color(250, 252, 255));

        JPanel fileButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        fileButtons.setOpaque(false);

        browseButton = new JButton("Ouvrir fichier Excel (.xlsx)...");
        browseButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        browseButton.setBackground(new Color(24, 119, 242));
        browseButton.setForeground(Color.WHITE);
        browseButton.setFocusPainted(false);
        browseButton.addActionListener(e -> chooseExcelFile());
        fileButtons.add(browseButton);

        createSampleButton = new JButton("Générer modèle XLSX");
        createSampleButton.setFont(new Font("SansSerif", Font.PLAIN, 12));
        createSampleButton.addActionListener(e -> generateSampleFile());
        fileButtons.add(createSampleButton);

        fileBar.add(new JLabel("Fichier Excel : "), BorderLayout.WEST);
        fileBar.add(filePathField, BorderLayout.CENTER);
        fileBar.add(fileButtons, BorderLayout.EAST);
        topPanel.add(fileBar, BorderLayout.NORTH);

        add(topPanel, BorderLayout.NORTH);

        // Center: JTable preview
        String[] columnNames = {
                "N°",
                "Col 1 (Nom)",
                "Col 2 (Prénom)",
                "Col 3 (Date de Naissance)",
                "Col 4 (Résultat / Alerte retournée)",
                "Statut"
        };
        tableModel = new DefaultTableModel(columnNames, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return c >= 1 && c <= 4;
            }
        };

        dataTable = new JTable(tableModel);
        dataTable.setRowHeight(24);
        dataTable.setFont(new Font("SansSerif", Font.PLAIN, 12));
        dataTable.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 12));
        dataTable.getColumnModel().getColumn(0).setPreferredWidth(45);
        dataTable.getColumnModel().getColumn(1).setPreferredWidth(160);
        dataTable.getColumnModel().getColumn(2).setPreferredWidth(160);
        dataTable.getColumnModel().getColumn(3).setPreferredWidth(140);
        dataTable.getColumnModel().getColumn(4).setPreferredWidth(320);
        dataTable.getColumnModel().getColumn(5).setPreferredWidth(100);

        dataTable.getColumnModel().getColumn(5).setCellRenderer(new StatusCellRenderer());

        JScrollPane tableScroll = new JScrollPane(dataTable);
        tableScroll.setBorder(BorderFactory.createTitledBorder(" Données à traiter (Feuille 1) "));

        // Bottom: Controls, Progress, Logs
        JPanel bottomPanel = new JPanel(new BorderLayout(8, 8));
        bottomPanel.setOpaque(false);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6));
        controls.setOpaque(false);

        startBatchButton = new JButton("▶ Lancer la Recherche Automatisée (Formulaire 2)");
        startBatchButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        startBatchButton.setBackground(new Color(20, 140, 50));
        startBatchButton.setForeground(Color.WHITE);
        startBatchButton.setEnabled(false);
        startBatchButton.addActionListener(e -> startBatchProcess());
        controls.add(startBatchButton);

        stopBatchButton = new JButton("■ Arrêter");
        stopBatchButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        stopBatchButton.setEnabled(false);
        stopBatchButton.addActionListener(e -> stopBatchProcess());
        controls.add(stopBatchButton);

        saveButton = new JButton("💾 Enregistrer Excel");
        saveButton.setFont(new Font("SansSerif", Font.PLAIN, 12));
        saveButton.setEnabled(false);
        saveButton.addActionListener(e -> saveExcelFile());
        controls.add(saveButton);

        controls.add(new JLabel("  Délai entre requêtes (ms) :"));
        delaySpinner = new JSpinner(new SpinnerNumberModel(1200, 200, 10000, 200));
        controls.add(delaySpinner);

        bottomPanel.add(controls, BorderLayout.NORTH);

        // Progress Bar
        JPanel progressPanel = new JPanel(new BorderLayout(6, 4));
        progressPanel.setOpaque(false);
        progressBar = new JProgressBar(0, 100);
        progressBar.setStringPainted(true);
        progressLabel = new JLabel("Prêt. Veuillez charger un fichier Excel pour commencer.");
        progressLabel.setFont(new Font("SansSerif", Font.PLAIN, 11));
        progressPanel.add(progressBar, BorderLayout.NORTH);
        progressPanel.add(progressLabel, BorderLayout.SOUTH);
        bottomPanel.add(progressPanel, BorderLayout.CENTER);

        // Console Logs
        logArea = new JTextArea(6, 40);
        logArea.setEditable(false);
        logArea.setFont(new Font("Monospaced", Font.PLAIN, 11));
        logArea.setBackground(new Color(20, 24, 33));
        logArea.setForeground(new Color(220, 230, 240));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder(" Journal d'exécution du traitement par lot "));
        bottomPanel.add(logScroll, BorderLayout.SOUTH);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableScroll, bottomPanel);
        split.setResizeWeight(0.6);
        add(split, BorderLayout.CENTER);
    }

    public void appendLog(String msg) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(msg + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    private void chooseExcelFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Sélectionner un fichier Excel (.xlsx)");
        chooser.setFileFilter(new FileNameExtensionFilter("Fichiers Excel (*.xlsx)", "xlsx"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadExcelFile(chooser.getSelectedFile());
        }
    }

    public void loadExcelFile(File file) {
        try (FileInputStream fis = new FileInputStream(file)) {
            this.currentXlsxFile = file;
            this.workbook = new XSSFWorkbook(fis);
            this.sheet = workbook.getSheetAt(0);

            filePathField.setText(file.getAbsolutePath());
            tableModel.setRowCount(0);

            DataFormatter formatter = new DataFormatter();
            int rowsCount = sheet.getLastRowNum();

            for (int r = 1; r <= rowsCount; r++) { // Ignorer ligne d'en-tête (ligne 0)
                Row row = sheet.getRow(r);
                if (row == null) continue;

                String col1 = formatter.formatCellValue(row.getCell(0)).trim(); // Nom
                String col2 = formatter.formatCellValue(row.getCell(1)).trim(); // Prénom
                String col3 = formatter.formatCellValue(row.getCell(2)).trim(); // Date Naissance
                String col4 = formatter.formatCellValue(row.getCell(3)).trim(); // Résultat / Alerte

                if (col1.isEmpty() && col2.isEmpty() && col3.isEmpty()) continue;

                tableModel.addRow(new Object[]{
                        r,
                        col1,
                        col2,
                        col3,
                        col4,
                        col4.isEmpty() ? "En attente" : "Traité"
                });
            }

            appendLog("Fichier chargé : " + file.getName() + " (" + tableModel.getRowCount() + " lignes à traiter).");
            startBatchButton.setEnabled(tableModel.getRowCount() > 0);
            saveButton.setEnabled(true);
            progressLabel.setText(tableModel.getRowCount() + " ligne(s) chargée(s). Prêt à démarrer.");
            progressBar.setMaximum(tableModel.getRowCount());
            progressBar.setValue(0);

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Erreur de lecture du fichier Excel : " + ex.getMessage(), "Erreur", JOptionPane.ERROR_MESSAGE);
            appendLog("Erreur chargement Excel : " + ex.getMessage());
        }
    }

    private void generateSampleFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File("modele_sidjilcom_personne_physique.xlsx"));
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File target = chooser.getSelectedFile();
            if (!target.getName().toLowerCase().endsWith(".xlsx")) {
                target = new File(target.getAbsolutePath() + ".xlsx");
            }
            try (Workbook wb = new XSSFWorkbook()) {
                Sheet s = wb.createSheet("Personnes Physiques");
                Row header = s.createRow(0);
                header.createCell(0).setCellValue("Nom");
                header.createCell(1).setCellValue("Prenom");
                header.createCell(2).setCellValue("Date_Naissance");
                header.createCell(3).setCellValue("Resultat_Alerte");

                String[][] samples = {
                        {"BENALIA", "MOHAMED", "12/04/1980"},
                        {"SAIDI", "KARIM", "25/08/1975"},
                        {"MEZIANE", "AMINE", "03/11/1990"},
                        {"CHERIF", "DJAMEL", "18/02/1985"}
                };

                for (int i = 0; i < samples.length; i++) {
                    Row r = s.createRow(i + 1);
                    r.createCell(0).setCellValue(samples[i][0]);
                    r.createCell(1).setCellValue(samples[i][1]);
                    r.createCell(2).setCellValue(samples[i][2]);
                    r.createCell(3).setCellValue("");
                }

                try (FileOutputStream fos = new FileOutputStream(target)) {
                    wb.write(fos);
                }
                appendLog("Modèle généré avec succès : " + target.getAbsolutePath());
                loadExcelFile(target);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Erreur création modèle: " + ex.getMessage());
            }
        }
    }

    private void startBatchProcess() {
        if (tableModel.getRowCount() == 0) return;

        isRunning = true;
        startBatchButton.setEnabled(false);
        stopBatchButton.setEnabled(true);
        browseButton.setEnabled(false);

        int delay = (Integer) delaySpinner.getValue();

        worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() {
                appendLog("=================================================================");
                appendLog("DÉMARRAGE DU TRAITEMENT PAR LOT (Recherche Personne Physique)...");
                appendLog("Nombre total de lignes : " + tableModel.getRowCount());
                appendLog("=================================================================");

                // Étape préalable : S'assurer que le mode Personne Physique est sélectionné
                client.selectRecherchePersonnePhysique();

                for (int i = 0; i < tableModel.getRowCount(); i++) {
                    if (!isRunning || isCancelled()) {
                        appendLog("Traitement interrompu par l'utilisateur.");
                        break;
                    }

                    int rowNum = (Integer) tableModel.getValueAt(i, 0);
                    String nom = (String) tableModel.getValueAt(i, 1);
                    String prenom = (String) tableModel.getValueAt(i, 2);
                    String dateNaissance = (String) tableModel.getValueAt(i, 3);

                    publish(new BatchUpdate(i, "En cours...", "Recherche en cours..."));

                    appendLog("\n>>> Ligne " + (i + 1) + " / " + tableModel.getRowCount() + " : [" + nom + " | " + prenom + " | " + dateNaissance + "]");

                    // Soumission de la recherche Personne Physique (Formulaire 2)
                    SearchResult res = client.searchPersonnePhysique2(nom, prenom, dateNaissance);

                    String resultString = res.getFormattedResult();
                    String status = res.isNoResultFound() ? "Aucun résultat" : (res.isSuccess() ? "Trouvé" : "Erreur");

                    // Mise à jour de la feuille Excel POI en mémoire
                    if (sheet != null) {
                        Row r = sheet.getRow(rowNum);
                        if (r == null) r = sheet.createRow(rowNum);
                        Cell c4 = r.getCell(3, Row.MissingCellPolicy.CREATE_NULL_AS_BLANK);
                        c4.setCellValue(resultString);
                    }

                    publish(new BatchUpdate(i, status, resultString));

                    // ÉTAPE 9 : Visiter la page avec le bouton personne physique pour réinitialiser la recherche suivante
                    if (i < tableModel.getRowCount() - 1 && isRunning) {
                        client.resetAndReturnToRecherchePP();
                        try {
                            Thread.sleep(delay);
                        } catch (InterruptedException ignored) {}
                    }
                }
                return null;
            }

            @Override
            protected void process(List<BatchUpdate> chunks) {
                for (BatchUpdate u : chunks) {
                    tableModel.setValueAt(u.result, u.rowIndex, 4);
                    tableModel.setValueAt(u.status, u.rowIndex, 5);
                    progressBar.setValue(u.rowIndex + 1);
                    progressLabel.setText("Traitement : " + (u.rowIndex + 1) + " / " + tableModel.getRowCount());
                }
            }

            @Override
            protected void done() {
                isRunning = false;
                startBatchButton.setEnabled(true);
                stopBatchButton.setEnabled(false);
                browseButton.setEnabled(true);
                progressLabel.setText("Traitement terminé (" + tableModel.getRowCount() + " lignes traitées).");
                appendLog("=================================================================");
                appendLog("TRAITEMENT TERMINÉ. N'oubliez pas d'enregistrer le fichier Excel.");
                appendLog("=================================================================");
            }
        };

        worker.execute();
    }

    private void stopBatchProcess() {
        isRunning = false;
        if (worker != null) {
            worker.cancel(true);
        }
        stopBatchButton.setEnabled(false);
        startBatchButton.setEnabled(true);
        browseButton.setEnabled(true);
        appendLog("Arrêt demandé par l'utilisateur.");
    }

    private void saveExcelFile() {
        if (workbook == null || currentXlsxFile == null) return;
        try (FileOutputStream fos = new FileOutputStream(currentXlsxFile)) {
            workbook.write(fos);
            JOptionPane.showMessageDialog(this, "Fichier enregistré avec succès :\n" + currentXlsxFile.getAbsolutePath(), "Succès", JOptionPane.INFORMATION_MESSAGE);
            appendLog("Fichier enregistré : " + currentXlsxFile.getAbsolutePath());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Erreur d'enregistrement : " + ex.getMessage(), "Erreur", JOptionPane.ERROR_MESSAGE);
            appendLog("Erreur d'enregistrement : " + ex.getMessage());
        }
    }

    private static class BatchUpdate {
        final int rowIndex;
        final String status;
        final String result;
        BatchUpdate(int r, String s, String res) {
            this.rowIndex = r;
            this.status = s;
            this.result = res;
        }
    }

    private static class StatusCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object val, boolean sel, boolean focus, int row, int col) {
            Component c = super.getTableCellRendererComponent(table, val, sel, focus, row, col);
            String text = (val != null) ? val.toString() : "";
            if ("Trouvé".equalsIgnoreCase(text)) {
                c.setBackground(new Color(220, 250, 230));
                c.setForeground(new Color(20, 120, 40));
            } else if ("Aucun résultat".equalsIgnoreCase(text)) {
                c.setBackground(new Color(254, 243, 199));
                c.setForeground(new Color(180, 83, 9));
            } else if ("Erreur".equalsIgnoreCase(text)) {
                c.setBackground(new Color(254, 226, 226));
                c.setForeground(new Color(185, 28, 28));
            } else if ("En cours...".equalsIgnoreCase(text)) {
                c.setBackground(new Color(224, 242, 254));
                c.setForeground(new Color(3, 105, 161));
            } else {
                c.setBackground(Color.WHITE);
                c.setForeground(Color.BLACK);
            }
            return c;
        }
    }
}
