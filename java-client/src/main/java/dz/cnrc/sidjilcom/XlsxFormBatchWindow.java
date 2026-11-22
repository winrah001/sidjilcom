package dz.cnrc.sidjilcom;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.*;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.awt.Color;
import java.awt.Font;

/**
 * Deuxième Fenêtre : Traitement automatisé de formulaires Sidjilcom (CNRC)
 * à partir d'un fichier Excel (.xlsx).
 *
 * Fonctionnalités principales :
 * 1. Boîte de dialogue pour ouvrir un fichier .xlsx (4 colonnes, plusieurs lignes).
 * 2. Formulaire 2 (Recherche) :
 *    - Colonne 1 -> Première entrée du formulaire 2
 *    - Colonne 2 -> Deuxième entrée du formulaire 2
 *    - Colonne 3 -> Entrée de date du formulaire 2
 *    - Soumission via bouton "Rechercher" (requête HTTP)
 * 3. Récupération du texte d'alerte / résultat de la réponse :
 *    - Si texte d'alerte trouvé -> copié dans la 4ème colonne du fichier Excel.
 *    - Si rien n'est trouvé -> enregistre "nothing to fined" dans la colonne 4
 *      et/ou affiche une alerte GUI avec le texte "nothing to fined".
 * 4. Répète l'opération pour chaque ligne de la feuille.
 * 5. Enregistre le fichier Excel mis à jour.
 */
public class XlsxFormBatchWindow extends JFrame {

    private static final String REPERTOIRE_BASE_URL = "https://sidjilcom.cnrc.dz/group/sidjilcom/repertoire-des-commercants";
    private static final String DEFAULT_TARGET_URL = "https://sidjilcom.cnrc.dz/group/sidjilcom/repertoire-des-commercants?p_p_id=dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK&p_p_lifecycle=0&p_p_state=normal&p_p_mode=view&_dz_cnrc_sidjilcom_recherchedetaillee_portlet_RechercheDetailleePortlet_INSTANCE_yxIgukiX3JGK_mvcPath=%2FrecherchePP.jsp";

    private final HttpClient httpClient;
    private final SessionCookieManager sessionCookieManager;

    // Excel & Data State
    private File currentXlsxFile;
    private Workbook workbook;
    private Sheet sheet;

    // UI Components
    private JTextField filePathField;
    private JButton browseButton;
    private JButton createSampleButton;
    private JButton startBatchButton;
    private JButton stopBatchButton;
    private JButton saveXlsxButton;

    private JTable dataTable;
    private DefaultTableModel tableModel;
    private JProgressBar progressBar;
    private JLabel progressLabel;
    private JTextArea logArea;

    // Options
    private JCheckBox showGuiAlertCheckBox;
    private JCheckBox writeNothingFoundCheckBox;
    private JSpinner delaySpinner;

    // Worker state
    private SwingWorker<Void, BatchProgressUpdate> currentWorker;
    private volatile boolean isRunning = false;

    public XlsxFormBatchWindow(HttpClient httpClient, SessionCookieManager sessionCookieManager) {
        super("Sidjilcom CNRC — Remplissage Automatique & Recherche depuis Fichier Excel (.xlsx)");
        this.sessionCookieManager = (sessionCookieManager != null) ? sessionCookieManager : new SessionCookieManager();
        this.httpClient = (httpClient != null) ? httpClient : HttpClient.newBuilder()
                .cookieHandler(this.sessionCookieManager)
                .connectTimeout(Duration.ofSeconds(15))
                .build();

        initUI();
    }

    private void initUI() {
        setSize(1000, 750);
        setMinimumSize(new Dimension(850, 600));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        JPanel contentPane = new JPanel(new BorderLayout(10, 10));
        contentPane.setBorder(new EmptyBorder(14, 14, 14, 14));
        contentPane.setBackground(new Color(245, 247, 250));

        // 1. Top Panel (Header + File Picker)
        JPanel topPanel = new JPanel(new BorderLayout(8, 8));
        topPanel.setOpaque(false);

        // Header Title
        JPanel titlePanel = new JPanel(new BorderLayout());
        titlePanel.setOpaque(false);
        JLabel titleLabel = new JLabel("Traitement XLSX Automatisé — Formulaire 2 (Repertoire des Commerçants)");
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 17));
        titleLabel.setForeground(new Color(24, 43, 73));

        JLabel descLabel = new JLabel("Lit les colonnes 1, 2, 3 d'un fichier .xlsx, soumet la recherche HTTP au portail CNRC et écrit l'alerte/résultat dans la colonne 4.");
        descLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
        descLabel.setForeground(new Color(90, 105, 120));

        titlePanel.add(titleLabel, BorderLayout.NORTH);
        titlePanel.add(descLabel, BorderLayout.SOUTH);
        topPanel.add(titlePanel, BorderLayout.NORTH);

        // File Selection Bar
        JPanel fileBar = new JPanel(new BorderLayout(8, 8));
        fileBar.setOpaque(false);
        fileBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(210, 218, 230), 1),
                new EmptyBorder(10, 12, 10, 12)
        ));
        fileBar.setBackground(Color.WHITE);

        filePathField = new JTextField();
        filePathField.setEditable(false);
        filePathField.setFont(new Font("SansSerif", Font.PLAIN, 12));
        filePathField.setBackground(new Color(250, 252, 255));
        filePathField.setText("Aucun fichier sélectionné. Cliquez sur 'Ouvrir fichier Excel (.xlsx)'...");

        JPanel fileButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        fileButtons.setOpaque(false);

        browseButton = new JButton("Ouvrir fichier Excel (.xlsx)...");
        browseButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        browseButton.setBackground(new Color(24, 119, 242));
        browseButton.setForeground(Color.WHITE);
        browseButton.setFocusPainted(false);
        browseButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        browseButton.addActionListener(e -> openFileChooserDialog());
        fileButtons.add(browseButton);

        createSampleButton = new JButton("Créer modèle XLSX");
        createSampleButton.setFont(new Font("SansSerif", Font.PLAIN, 12));
        createSampleButton.setToolTipText("Génère un exemple de fichier Excel prêt à l'emploi avec les 4 colonnes");
        createSampleButton.addActionListener(e -> createSampleXlsxFile());
        fileButtons.add(createSampleButton);

        fileBar.add(new JLabel("Fichier source (.xlsx) : "), BorderLayout.WEST);
        fileBar.add(filePathField, BorderLayout.CENTER);
        fileBar.add(fileButtons, BorderLayout.EAST);

        topPanel.add(fileBar, BorderLayout.SOUTH);
        contentPane.add(topPanel, BorderLayout.NORTH);

        // 2. Center Panel: SplitPane (Table + Logs/Controls)
        JPanel centerPanel = new JPanel(new BorderLayout(8, 8));
        centerPanel.setOpaque(false);

        // Setup JTable for the 4 columns
        String[] columnNames = {
                "Ligne",
                "Col 1 (Input 1 - N° RC / Dénomination)",
                "Col 2 (Input 2 - Wilaya / Sigle)",
                "Col 3 (Input 3 - Date)",
                "Col 4 (Résultat / Alerte retournée)",
                "Statut"
        };
        tableModel = new DefaultTableModel(columnNames, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return column >= 1 && column <= 4; // Allow manual edits
            }
        };

        dataTable = new JTable(tableModel);
        dataTable.setFont(new Font("SansSerif", Font.PLAIN, 12));
        dataTable.setRowHeight(24);
        dataTable.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 12));
        dataTable.getTableHeader().setBackground(new Color(240, 243, 248));

        // Column widths
        dataTable.getColumnModel().getColumn(0).setPreferredWidth(50);
        dataTable.getColumnModel().getColumn(1).setPreferredWidth(210);
        dataTable.getColumnModel().getColumn(2).setPreferredWidth(160);
        dataTable.getColumnModel().getColumn(3).setPreferredWidth(120);
        dataTable.getColumnModel().getColumn(4).setPreferredWidth(260);
        dataTable.getColumnModel().getColumn(5).setPreferredWidth(110);

        // Custom renderer for status and alert text
        dataTable.getColumnModel().getColumn(5).setCellRenderer(new StatusCellRenderer());

        JScrollPane tableScrollPane = new JScrollPane(dataTable);
        tableScrollPane.setBorder(BorderFactory.createTitledBorder(" Données de la feuille Excel (Feuille 1) "));

        // Action Toolbar & Options
        JPanel actionPanel = new JPanel(new BorderLayout(8, 8));
        actionPanel.setOpaque(false);

        JPanel buttonsLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        buttonsLeft.setOpaque(false);

        startBatchButton = new JButton("Démarrer la recherche automatique (Rechercher)");
        startBatchButton.setFont(new Font("SansSerif", Font.BOLD, 13));
        startBatchButton.setBackground(new Color(40, 167, 69));
        startBatchButton.setForeground(Color.WHITE);
        startBatchButton.setFocusPainted(false);
        startBatchButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        startBatchButton.setEnabled(false);
        startBatchButton.addActionListener(e -> startBatchProcessing());
        buttonsLeft.add(startBatchButton);

        stopBatchButton = new JButton("Arrêter");
        stopBatchButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        stopBatchButton.setBackground(new Color(220, 53, 69));
        stopBatchButton.setForeground(Color.WHITE);
        stopBatchButton.setFocusPainted(false);
        stopBatchButton.setEnabled(false);
        stopBatchButton.addActionListener(e -> stopBatchProcessing());
        buttonsLeft.add(stopBatchButton);

        saveXlsxButton = new JButton("Enregistrer le fichier XLSX mis à jour");
        saveXlsxButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        saveXlsxButton.setBackground(new Color(13, 110, 253));
        saveXlsxButton.setForeground(Color.WHITE);
        saveXlsxButton.setFocusPainted(false);
        saveXlsxButton.setCursor(new Cursor(Cursor.HAND_CURSOR));
        saveXlsxButton.setEnabled(false);
        saveXlsxButton.addActionListener(e -> saveUpdatedXlsxFile());
        buttonsLeft.add(saveXlsxButton);

        // Options (Alert dialog, delay)
        JPanel optionsRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 4));
        optionsRight.setOpaque(false);

        showGuiAlertCheckBox = new JCheckBox("Alerte GUI si rien trouvé (\"nothing to fined\")", false);
        showGuiAlertCheckBox.setFont(new Font("SansSerif", Font.PLAIN, 11));
        showGuiAlertCheckBox.setOpaque(false);
        showGuiAlertCheckBox.setToolTipText("Affiche une boîte de dialogue 'nothing to fined' pour chaque ligne sans résultat");
        optionsRight.add(showGuiAlertCheckBox);

        writeNothingFoundCheckBox = new JCheckBox("Écrire 'nothing to fined' en col 4", true);
        writeNothingFoundCheckBox.setFont(new Font("SansSerif", Font.PLAIN, 11));
        writeNothingFoundCheckBox.setOpaque(false);
        optionsRight.add(writeNothingFoundCheckBox);

        optionsRight.add(new JLabel("Délai (ms):"));
        delaySpinner = new JSpinner(new SpinnerNumberModel(500, 100, 5000, 100));
        delaySpinner.setPreferredSize(new Dimension(65, 24));
        optionsRight.add(delaySpinner);

        actionPanel.add(buttonsLeft, BorderLayout.WEST);
        actionPanel.add(optionsRight, BorderLayout.EAST);

        // Progress bar + Label
        JPanel progressPanel = new JPanel(new BorderLayout(6, 4));
        progressPanel.setOpaque(false);
        progressBar = new JProgressBar(0, 100);
        progressBar.setStringPainted(true);
        progressBar.setString("En attente de démarrage");

        progressLabel = new JLabel("Lignes prêtes : 0");
        progressLabel.setFont(new Font("SansSerif", Font.PLAIN, 11));
        progressLabel.setForeground(new Color(80, 90, 100));

        progressPanel.add(progressLabel, BorderLayout.NORTH);
        progressPanel.add(progressBar, BorderLayout.SOUTH);

        // Log Console Area
        JPanel logContainer = new JPanel(new BorderLayout());
        logContainer.setOpaque(false);
        logContainer.setBorder(BorderFactory.createTitledBorder(" Journal d'exécution des requêtes HTTP (Formulaire 2) "));
        logArea = new JTextArea(6, 40);
        logArea.setEditable(false);
        logArea.setFont(new Font("Monospaced", Font.PLAIN, 11));
        logArea.setBackground(new Color(25, 29, 36));
        logArea.setForeground(new Color(220, 230, 242));
        JScrollPane logScroll = new JScrollPane(logArea);
        logContainer.add(logScroll, BorderLayout.CENTER);

        // Assemble center components
        JPanel bottomCenter = new JPanel(new BorderLayout(6, 6));
        bottomCenter.setOpaque(false);
        bottomCenter.add(actionPanel, BorderLayout.NORTH);
        bottomCenter.add(progressPanel, BorderLayout.CENTER);
        bottomCenter.add(logContainer, BorderLayout.SOUTH);

        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tableScrollPane, bottomCenter);
        splitPane.setResizeWeight(0.58);
        splitPane.setOpaque(false);
        splitPane.setBorder(null);

        centerPanel.add(splitPane, BorderLayout.CENTER);
        contentPane.add(centerPanel, BorderLayout.CENTER);

        setContentPane(contentPane);

        appendLog("Deuxième fenêtre initialisée.");
        appendLog("1. Cliquez sur 'Ouvrir fichier Excel (.xlsx)' pour charger votre fichier contenant 4 colonnes.");
        appendLog("2. Le Formulaire 2 recevra : Col 1 -> 1er champ, Col 2 -> 2e champ, Col 3 -> Date.");
        appendLog("3. La requête 'Rechercher' sera soumise et le texte d'alerte sera écrit dans la colonne 4.");
    }

    /**
     * Ouvre la boîte de dialogue JFileChooser pour sélectionner le fichier .xlsx
     */
    private void openFileChooserDialog() {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("Sélectionner le fichier Excel (.xlsx)");
        fileChooser.setFileFilter(new FileNameExtensionFilter("Fichiers Excel (*.xlsx)", "xlsx"));
        fileChooser.setAcceptAllFileFilterUsed(false);

        int userSelection = fileChooser.showOpenDialog(this);
        if (userSelection == JFileChooser.APPROVE_OPTION) {
            File selectedFile = fileChooser.getSelectedFile();
            loadXlsxFile(selectedFile);
        }
    }

    /**
     * Charge le fichier XLSX dans le classeur POI et affiche son contenu dans la JTable.
     */
    private void loadXlsxFile(File file) {
        try (FileInputStream fis = new FileInputStream(file)) {
            workbook = WorkbookFactory.create(fis);
            if (workbook.getNumberOfSheets() == 0) {
                JOptionPane.showMessageDialog(this, "Le classeur Excel ne contient aucune feuille.", "Erreur", JOptionPane.ERROR_MESSAGE);
                return;
            }

            sheet = workbook.getSheetAt(0); // Premiere feuille du fichier
            currentXlsxFile = file;
            filePathField.setText(file.getAbsolutePath());

            // Vider la table
            tableModel.setRowCount(0);
            DataFormatter formatter = new DataFormatter();

            int rowCount = 0;
            int lastRowNum = sheet.getLastRowNum();

            for (int i = 0; i <= lastRowNum; i++) {
                Row row = sheet.getRow(i);
                if (row == null) continue;

                String col1 = getCellValueAsString(row.getCell(0), formatter);
                String col2 = getCellValueAsString(row.getCell(1), formatter);
                String col3 = getCellValueAsString(row.getCell(2), formatter);
                String col4 = getCellValueAsString(row.getCell(3), formatter);

                // Si toute la ligne est vide, on l'ignore
                if (col1.isEmpty() && col2.isEmpty() && col3.isEmpty() && col4.isEmpty()) {
                    continue;
                }

                tableModel.addRow(new Object[]{
                        i + 1, col1, col2, col3, col4, "En attente"
                });
                rowCount++;
            }

            startBatchButton.setEnabled(rowCount > 0);
            saveXlsxButton.setEnabled(true);
            progressLabel.setText(String.format("Fichier chargé : %s — %d ligne(s) détectée(s)", file.getName(), rowCount));
            progressBar.setMaximum(rowCount);
            progressBar.setValue(0);
            progressBar.setString(String.format("0 / %d ligne(s)", rowCount));

            appendLog(String.format("Fichier chargé avec succès : %s (%d lignes)", file.getName(), rowCount));

        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                    "Impossible de lire le fichier Excel : " + ex.getMessage(),
                    "Erreur de lecture", JOptionPane.ERROR_MESSAGE);
            appendLog("Erreur lors de la lecture du fichier : " + ex.getMessage());
        }
    }

    private String getCellValueAsString(Cell cell, DataFormatter formatter) {
        if (cell == null) return "";
        try {
            return formatter.formatCellValue(cell).trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    /**
     * Crée un fichier modèle XLSX avec 4 colonnes et quelques données d'exemple.
     */
    private void createSampleXlsxFile() {
        JFileChooser saveChooser = new JFileChooser();
        saveChooser.setDialogTitle("Enregistrer le fichier modèle Excel (.xlsx)");
        saveChooser.setSelectedFile(new File("modele_recherche_sidjilcom.xlsx"));
        saveChooser.setFileFilter(new FileNameExtensionFilter("Fichiers Excel (*.xlsx)", "xlsx"));

        int result = saveChooser.showSaveDialog(this);
        if (result == JFileChooser.APPROVE_OPTION) {
            File target = saveChooser.getSelectedFile();
            if (!target.getName().toLowerCase().endsWith(".xlsx")) {
                target = new File(target.getAbsolutePath() + ".xlsx");
            }

            try (Workbook wb = new XSSFWorkbook()) {
                Sheet sh = wb.createSheet("Recherche Simple");

                // Headers
                Row headerRow = sh.createRow(0);
                headerRow.createCell(0).setCellValue("Num_RC_ou_Denomination");
                headerRow.createCell(1).setCellValue("Wilaya_ou_Sigle");
                headerRow.createCell(2).setCellValue("Date");
                headerRow.createCell(3).setCellValue("Resultat_Alerte");

                // Exemples de lignes
                Row r1 = sh.createRow(1);
                r1.createCell(0).setCellValue("16/00-1234567B19");
                r1.createCell(1).setCellValue("16 - Alger");
                r1.createCell(2).setCellValue("15/01/2020");
                r1.createCell(3).setCellValue(""); // Vide pour recevoir l'alerte

                Row r2 = sh.createRow(2);
                r2.createCell(0).setCellValue("SARL ALGERIE IMPORT");
                r2.createCell(1).setCellValue("09 - Blida");
                r2.createCell(2).setCellValue("01/06/2018");
                r2.createCell(3).setCellValue("");

                Row r3 = sh.createRow(3);
                r3.createCell(0).setCellValue("99/99-0000000X00");
                r3.createCell(1).setCellValue("31 - Oran");
                r3.createCell(2).setCellValue("10/10/2022");
                r3.createCell(3).setCellValue("");

                try (FileOutputStream fos = new FileOutputStream(target)) {
                    wb.write(fos);
                }

                JOptionPane.showMessageDialog(this,
                        "Fichier modèle créé avec succès :\n" + target.getAbsolutePath(),
                        "Modèle Créé", JOptionPane.INFORMATION_MESSAGE);

                loadXlsxFile(target);

            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Erreur création modèle : " + ex.getMessage(), "Erreur", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    /**
     * Démarre le traitement séquentiel en arrière-plan ligne par ligne.
     */
    private void startBatchProcessing() {
        if (tableModel.getRowCount() == 0) {
            JOptionPane.showMessageDialog(this, "Aucune donnée à traiter.", "Information", JOptionPane.WARNING_MESSAGE);
            return;
        }

        isRunning = true;
        startBatchButton.setEnabled(false);
        stopBatchButton.setEnabled(true);
        browseButton.setEnabled(false);

        appendLog("=== Début du traitement automatique ligne par ligne ===");

        int delay = (Integer) delaySpinner.getValue();
        boolean showGuiAlert = showGuiAlertCheckBox.isSelected();
        boolean writeNothingFound = writeNothingFoundCheckBox.isSelected();

        currentWorker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws Exception {
                int totalRows = tableModel.getRowCount();

                for (int r = 0; r < totalRows; r++) {
                    if (!isRunning || isCancelled()) {
                        publish(new BatchProgressUpdate(r, totalRows, "Interrompu", "Traitement arrêté par l'utilisateur."));
                        break;
                    }

                    int lineNum = (Integer) tableModel.getValueAt(r, 0);
                    String col1 = String.valueOf(tableModel.getValueAt(r, 1));
                    String col2 = String.valueOf(tableModel.getValueAt(r, 2));
                    String col3 = String.valueOf(tableModel.getValueAt(r, 3));

                    publish(new BatchProgressUpdate(r, totalRows, "En cours...",
                            String.format("Ligne %d : Col1='%s', Col2='%s', Col3='%s'", lineNum, col1, col2, col3)));

                    // Exécution de la requête HTTP vers le Formulaire 2
                    String alertResult = executeFormSearchRequest(col1, col2, col3);

                    boolean foundAlert = alertResult != null && !alertResult.trim().isEmpty();
                    String finalCol4Value;

                    if (foundAlert) {
                        finalCol4Value = alertResult;
                        publish(new BatchProgressUpdate(r, totalRows, "Succès",
                                String.format("Ligne %d - Alerte reçue : %s", lineNum, alertResult), finalCol4Value));
                    } else {
                        finalCol4Value = writeNothingFound ? "nothing to fined" : "";
                        publish(new BatchProgressUpdate(r, totalRows, "Rien trouvé",
                                String.format("Ligne %d - Aucun résultat -> nothing to fined", lineNum), finalCol4Value));

                        // Afficher alerte GUI si option cochée
                        if (showGuiAlert) {
                            final int currentLine = lineNum;
                            SwingUtilities.invokeLater(() -> {
                                JOptionPane.showMessageDialog(XlsxFormBatchWindow.this,
                                        "nothing to fined",
                                        "Alerte - Ligne " + currentLine,
                                        JOptionPane.INFORMATION_MESSAGE);
                            });
                        }
                    }

                    // Mise à jour de la feuille Excel POI
                    updatePoiSheetCell(lineNum - 1, 3, finalCol4Value);

                    if (delay > 0) {
                        Thread.sleep(delay);
                    }
                }
                return null;
            }

            @Override
            protected void process(List<BatchProgressUpdate> chunks) {
                for (BatchProgressUpdate update : chunks) {
                    int row = update.rowIndex;
                    if (update.finalValue != null) {
                        tableModel.setValueAt(update.finalValue, row, 4);
                    }
                    tableModel.setValueAt(update.status, row, 5);
                    dataTable.scrollRectToVisible(dataTable.getCellRect(row, 0, true));

                    progressBar.setValue(row + 1);
                    progressBar.setString(String.format("%d / %d lignes", row + 1, update.totalRows));

                    if (update.logMessage != null) {
                        appendLog(update.logMessage);
                    }
                }
            }

            @Override
            protected void done() {
                isRunning = false;
                startBatchButton.setEnabled(true);
                stopBatchButton.setEnabled(false);
                browseButton.setEnabled(true);
                saveXlsxButton.setEnabled(true);

                appendLog("=== Fin du traitement automatique ===");
                JOptionPane.showMessageDialog(XlsxFormBatchWindow.this,
                        "Traitement terminé avec succès !\nLes résultats ont été enregistrés dans la mémoire du classeur.\nCliquez sur 'Enregistrer le fichier XLSX mis à jour' pour sauvegarder sur disque.",
                        "Traitement Terminé", JOptionPane.INFORMATION_MESSAGE);
            }
        };

        currentWorker.execute();
    }

    /**
     * Arrête le traitement en cours.
     */
    private void stopBatchProcessing() {
        isRunning = false;
        if (currentWorker != null) {
            currentWorker.cancel(true);
        }
        appendLog("Arrêt demandé par l'utilisateur.");
    }

    /**
     * Met à jour une cellule spécifique dans l'objet Workbook POI.
     */
    private void updatePoiSheetCell(int sheetRowIndex, int cellColIndex, String value) {
        if (sheet == null) return;
        Row row = sheet.getRow(sheetRowIndex);
        if (row == null) {
            row = sheet.createRow(sheetRowIndex);
        }
        Cell cell = row.getCell(cellColIndex);
        if (cell == null) {
            cell = row.createCell(cellColIndex, CellType.STRING);
        }
        cell.setCellValue(value);
    }

    /**
     * Exécute la requête HTTP sur le portail Sidjilcom pour soumettre le Formulaire 2
     * et en extrait le texte d'alerte.
     */
    private String executeFormSearchRequest(String col1, String col2, String col3) {
        try {
            // 1. Envoi préalable de la requête GET Recherche (/repertoire-des-commercants) pour initialiser la session portlet
            try {
                HttpRequest.Builder rechReqBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(REPERTOIRE_BASE_URL))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "fr-FR,fr;q=0.9,ar;q=0.8,en;q=0.7")
                        .GET();
                sessionCookieManager.applyToRequest(rechReqBuilder);
                HttpResponse<String> rechResp = httpClient.send(rechReqBuilder.build(), HttpResponse.BodyHandlers.ofString());
                sessionCookieManager.ingestCookiesFromResponse(rechResp);
            } catch (Exception exRech) {
                // Poursuite avec recherchePP
            }

            // 2. GET sur la page cible (recherchePP.jsp) après réception de la réponse de Recherche
            String currPageUrl = DEFAULT_TARGET_URL;
            String pageHtml = "";
            int getHops = 0;
            while (getHops < 5) {
                getHops++;
                HttpRequest.Builder getPageReqBuilder = HttpRequest.newBuilder()
                        .uri(URI.create(currPageUrl))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36")
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                        .header("Accept-Language", "fr-FR,fr;q=0.9,ar;q=0.8,en;q=0.7")
                        .header("Referer", REPERTOIRE_BASE_URL)
                        .GET();
                sessionCookieManager.applyToRequest(getPageReqBuilder);

                HttpResponse<String> pageResp = httpClient.send(getPageReqBuilder.build(), HttpResponse.BodyHandlers.ofString());
                sessionCookieManager.ingestCookiesFromResponse(pageResp);
                pageHtml = pageResp.body();

                if (pageResp.statusCode() == 301 || pageResp.statusCode() == 302 || pageResp.statusCode() == 303 || pageResp.statusCode() == 307) {
                    String loc = pageResp.headers().firstValue("Location").orElse(null);
                    if (loc != null && !loc.trim().isEmpty()) {
                        currPageUrl = loc.startsWith("http") ? loc : ("https://sidjilcom.cnrc.dz" + (loc.startsWith("/") ? "" : "/") + loc);
                        if (currPageUrl.contains("login")) {
                            appendLog("Avertissement: Session Sidjilcom non connectée ou expirée. Veuillez vous authentifier dans la première fenêtre.");
                        }
                        continue;
                    }
                }
                break;
            }

            // 2. Extraire les formulaires et cibler le Formulaire 2 (Recherche)
            List<FormInfo> forms = parseFormsFromHtml(pageHtml);
            FormInfo targetForm = null;

            if (forms.size() >= 2) {
                targetForm = forms.get(1); // Deuxième formulaire selon la demande
            } else if (!forms.isEmpty()) {
                targetForm = forms.get(0);
            }

            String actionUrl = DEFAULT_TARGET_URL;
            Map<String, String> postData = new LinkedHashMap<>();

            if (targetForm != null) {
                if (targetForm.action != null && !targetForm.action.isEmpty()) {
                    actionUrl = targetForm.action.startsWith("http")
                            ? targetForm.action
                            : "https://sidjilcom.cnrc.dz" + targetForm.action;
                }
                // Récupérer tous les champs cachés du formulaire 2
                postData.putAll(targetForm.hiddenFields);

                // Affecter les 3 entrées demandées :
                // 1ère entrée -> col1
                // 2ème entrée -> col2
                // Entrée de date -> col3
                if (targetForm.inputNames.size() >= 1) {
                    postData.put(targetForm.inputNames.get(0), col1);
                } else {
                    postData.put("col1", col1);
                }

                if (targetForm.inputNames.size() >= 2) {
                    postData.put(targetForm.inputNames.get(1), col2);
                } else {
                    postData.put("col2", col2);
                }

                if (targetForm.dateInputName != null) {
                    postData.put(targetForm.dateInputName, col3);
                } else if (targetForm.inputNames.size() >= 3) {
                    postData.put(targetForm.inputNames.get(2), col3);
                } else {
                    postData.put("date", col3);
                }

                // Bouton Rechercher
                if (targetForm.submitButtonName != null) {
                    postData.put(targetForm.submitButtonName, "Rechercher");
                }
            } else {
                // Valeurs standards de repli pour la recherche Liferay Sidjilcom
                postData.put("keyword1", col1);
                postData.put("keyword2", col2);
                postData.put("date", col3);
                postData.put("action", "Rechercher");
            }

            // 3. Encoder le corps POST
            StringBuilder formBody = new StringBuilder();
            for (Map.Entry<String, String> entry : postData.entrySet()) {
                if (formBody.length() > 0) formBody.append("&");
                formBody.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8));
                formBody.append("=");
                formBody.append(URLEncoder.encode(entry.getValue() != null ? entry.getValue() : "", StandardCharsets.UTF_8));
            }

            HttpRequest.Builder postReqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(actionUrl))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko)")
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .header("Referer", DEFAULT_TARGET_URL);
            sessionCookieManager.applyToRequest(postReqBuilder);

            HttpRequest postReq = postReqBuilder
                    .POST(HttpRequest.BodyPublishers.ofString(formBody.toString()))
                    .build();

            HttpResponse<String> postResp = httpClient.send(postReq, HttpResponse.BodyHandlers.ofString());
            sessionCookieManager.ingestCookiesFromResponse(postResp);
            String responseHtml = postResp.body();

            // Si réponse 302/301, suivre la redirection pour obtenir le résultat
            if (postResp.statusCode() == 302 || postResp.statusCode() == 301) {
                String loc = postResp.headers().firstValue("Location").orElse(null);
                if (loc != null) {
                    String resolvedLoc = loc.startsWith("http") ? loc : ("https://sidjilcom.cnrc.dz" + (loc.startsWith("/") ? "" : "/") + loc);
                    HttpRequest.Builder followReqBuilder = HttpRequest.newBuilder()
                            .uri(URI.create(resolvedLoc))
                            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                            .GET();
                    sessionCookieManager.applyToRequest(followReqBuilder);

                    HttpResponse<String> followResp = httpClient.send(followReqBuilder.build(), HttpResponse.BodyHandlers.ofString());
                    sessionCookieManager.ingestCookiesFromResponse(followResp);
                    responseHtml = followResp.body();
                }
            }

            // 4. Extraire le texte d'alerte de la réponse
            String alertText = extractAlertText(responseHtml);
            return alertText;

        } catch (Exception ex) {
            appendLog("Erreur HTTP : " + ex.getMessage());
            return null;
        }
    }

    /**
     * Analyse le HTML et extrait le texte des alertes / messages de notification.
     */
    private String extractAlertText(String html) {
        if (html == null || html.isEmpty()) return null;

        // 1. Rechercher les bannières d'alerte standard Liferay / Bootstrap
        Pattern alertPattern = Pattern.compile(
                "<div[^>]*class=[\"'][^\"']*(?:alert|portlet-msg)[^\"']*[\"'][^>]*>([\\s\\S]*?)</div>",
                Pattern.CASE_INSENSITIVE
        );
        Matcher m = alertPattern.matcher(html);
        if (m.find()) {
            String rawText = m.group(1);
            String cleaned = cleanHtmlText(rawText);
            if (!cleaned.isEmpty()) {
                return cleaned;
            }
        }

        // 2. Recherche span d'alerte ou message d'erreur/info
        Pattern spanPattern = Pattern.compile(
                "<span[^>]*class=[\"'][^\"']*(?:alert|portlet-msg|message|error|success|info)[^\"']*[\"'][^>]*>([\\s\\S]*?)</span>",
                Pattern.CASE_INSENSITIVE
        );
        Matcher mSpan = spanPattern.matcher(html);
        if (mSpan.find()) {
            String cleaned = cleanHtmlText(mSpan.group(1));
            if (!cleaned.isEmpty()) {
                return cleaned;
            }
        }

        // 3. Rechercher les textes courants de recherche infructueuse ou de résultat
        Pattern customTextPattern = Pattern.compile(
                "(Aucun commerçant trouvé|Aucun résultat trouvé|Rien trouvé|Aucun enregistrement trouvé|Échec de recherche)",
                Pattern.CASE_INSENSITIVE
        );
        Matcher mCustom = customTextPattern.matcher(html);
        if (mCustom.find()) {
            return mCustom.group(1);
        }

        return null;
    }

    private String cleanHtmlText(String raw) {
        if (raw == null) return "";
        // Supprimer toutes les balises HTML
        String noTags = raw.replaceAll("<[^>]+>", " ");
        // Remplacer les entités HTML courantes
        noTags = noTags.replace("&nbsp;", " ")
                .replace("&eacute;", "é")
                .replace("&egrave;", "è")
                .replace("&agrave;", "à")
                .replace("&ocirc;", "ô")
                .replace("&ccedil;", "ç")
                .replace("&quot;", "\"")
                .replace("&amp;", "&");
        // Compacter les espaces multiples
        return noTags.replaceAll("\\s+", " ").trim();
    }

    /**
     * Parse les balises <form> dans le HTML pour extraire l'action, les champs cachés et les noms d'inputs.
     */
    private List<FormInfo> parseFormsFromHtml(String html) {
        List<FormInfo> list = new ArrayList<>();
        if (html == null) return list;

        Pattern formPattern = Pattern.compile("<form[^>]*>(.*?)</form>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
        Matcher formMatcher = formPattern.matcher(html);

        while (formMatcher.find()) {
            String formTagAndContent = formMatcher.group(0);
            FormInfo info = new FormInfo();

            // Extraire action
            Matcher actionMatcher = Pattern.compile("action=[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE).matcher(formTagAndContent);
            if (actionMatcher.find()) {
                info.action = actionMatcher.group(1);
            }

            // Extraire les inputs
            Pattern inputPattern = Pattern.compile("<input([^>]*)>", Pattern.CASE_INSENSITIVE);
            Matcher inputMatcher = inputPattern.matcher(formTagAndContent);

            while (inputMatcher.find()) {
                String attrs = inputMatcher.group(1);
                String name = getAttributeValue(attrs, "name");
                String type = getAttributeValue(attrs, "type").toLowerCase();
                String value = getAttributeValue(attrs, "value");

                if (name == null || name.isEmpty()) continue;

                if ("hidden".equals(type)) {
                    info.hiddenFields.put(name, value != null ? value : "");
                } else if ("submit".equals(type) || "button".equals(type)) {
                    info.submitButtonName = name;
                } else if ("date".equals(type) || name.toLowerCase().contains("date")) {
                    info.dateInputName = name;
                } else if ("text".equals(type) || type.isEmpty()) {
                    info.inputNames.add(name);
                }
            }

            list.add(info);
        }

        return list;
    }

    private String getAttributeValue(String tagAttrs, String attrName) {
        Pattern p = Pattern.compile(attrName + "=[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(tagAttrs);
        return m.find() ? m.group(1) : "";
    }

    /**
     * Sauvegarde le classeur Excel mis à jour sur disque.
     */
    private void saveUpdatedXlsxFile() {
        if (workbook == null) {
            JOptionPane.showMessageDialog(this, "Aucun classeur chargé.", "Avertissement", JOptionPane.WARNING_MESSAGE);
            return;
        }

        JFileChooser saveChooser = new JFileChooser();
        saveChooser.setDialogTitle("Enregistrer le fichier Excel mis à jour");

        if (currentXlsxFile != null) {
            String originalName = currentXlsxFile.getName();
            String suggestedName = originalName.contains(".")
                    ? originalName.substring(0, originalName.lastIndexOf('.')) + "_resultats.xlsx"
                    : originalName + "_resultats.xlsx";
            saveChooser.setSelectedFile(new File(currentXlsxFile.getParentFile(), suggestedName));
        }

        int userSelection = saveChooser.showSaveDialog(this);
        if (userSelection == JFileChooser.APPROVE_OPTION) {
            File targetFile = saveChooser.getSelectedFile();
            if (!targetFile.getName().toLowerCase().endsWith(".xlsx")) {
                targetFile = new File(targetFile.getAbsolutePath() + ".xlsx");
            }

            try (FileOutputStream fos = new FileOutputStream(targetFile)) {
                workbook.write(fos);
                JOptionPane.showMessageDialog(this,
                        "Fichier Excel enregistré avec succès :\n" + targetFile.getAbsolutePath(),
                        "Sauvegarde Réussie", JOptionPane.INFORMATION_MESSAGE);
                appendLog("Fichier enregistré : " + targetFile.getAbsolutePath());
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this,
                        "Erreur lors de la sauvegarde : " + ex.getMessage(),
                        "Erreur", JOptionPane.ERROR_MESSAGE);
                appendLog("Erreur sauvegarde : " + ex.getMessage());
            }
        }
    }

    private void appendLog(String message) {
        SwingUtilities.invokeLater(() -> {
            logArea.append(message + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    // Helper classes
    private static class FormInfo {
        String action;
        Map<String, String> hiddenFields = new LinkedHashMap<>();
        List<String> inputNames = new ArrayList<>();
        String dateInputName;
        String submitButtonName;
    }

    private static class BatchProgressUpdate {
        final int rowIndex;
        final int totalRows;
        final String status;
        final String logMessage;
        final String finalValue;

        BatchProgressUpdate(int rowIndex, int totalRows, String status, String logMessage) {
            this(rowIndex, totalRows, status, logMessage, null);
        }

        BatchProgressUpdate(int rowIndex, int totalRows, String status, String logMessage, String finalValue) {
            this.rowIndex = rowIndex;
            this.totalRows = totalRows;
            this.status = status;
            this.logMessage = logMessage;
            this.finalValue = finalValue;
        }
    }

    private static class StatusCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            if (!isSelected && value != null) {
                String text = value.toString();
                if ("Succès".equals(text) || "Terminé".equals(text)) {
                    c.setForeground(new Color(40, 167, 69));
                    c.setFont(c.getFont().deriveFont(Font.BOLD));
                } else if ("Rien trouvé".equals(text)) {
                    c.setForeground(new Color(230, 120, 23));
                    c.setFont(c.getFont().deriveFont(Font.BOLD));
                } else if ("En cours...".equals(text)) {
                    c.setForeground(new Color(13, 110, 253));
                    c.setFont(c.getFont().deriveFont(Font.BOLD));
                } else {
                    c.setForeground(Color.DARK_GRAY);
                }
            }
            return c;
        }
    }
}
