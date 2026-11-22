package dz.cnrc.sidjilcom.ui;

import dz.cnrc.sidjilcom.SessionCookieManager;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;

/**
 * Boîte de dialogue pour inspecter et copier les cookies de session.
 */
public class CookieInspectorDialog extends JDialog {

    public CookieInspectorDialog(Window parent, SessionCookieManager cookieManager) {
        super(parent, "Inspecteur des Cookies de Session Sidjilcom", ModalityType.APPLICATION_MODAL);
        setSize(650, 480);
        setLocationRelativeTo(parent);

        JPanel content = new JPanel(new BorderLayout(10, 10));
        content.setBorder(new EmptyBorder(12, 12, 12, 12));

        JLabel title = new JLabel("Cookies actifs dans le gestionnaire de session Java :");
        title.setFont(new Font("SansSerif", Font.BOLD, 13));
        content.add(title, BorderLayout.NORTH);

        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setFont(new Font("Monospaced", Font.PLAIN, 12));
        area.setText(cookieManager != null ? cookieManager.getDetailedCookieReport() : "Aucun gestionnaire de cookies");
        content.add(new JScrollPane(area), BorderLayout.CENTER);

        JPanel btnBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton copyBtn = new JButton("Copier la chaîne Cookie");
        copyBtn.addActionListener(e -> {
            if (cookieManager != null) {
                StringSelection sel = new StringSelection(cookieManager.getCookieHeaderString());
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, null);
                JOptionPane.showMessageDialog(this, "Chaîne 'Cookie' copiée dans le presse-papiers !", "Copié", JOptionPane.INFORMATION_MESSAGE);
            }
        });
        btnBar.add(copyBtn);

        JButton closeBtn = new JButton("Fermer");
        closeBtn.addActionListener(e -> dispose());
        btnBar.add(closeBtn);

        content.add(btnBar, BorderLayout.SOUTH);
        setContentPane(content);
    }
}
