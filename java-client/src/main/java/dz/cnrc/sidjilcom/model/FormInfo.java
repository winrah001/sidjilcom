package dz.cnrc.sidjilcom.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Représente la structure d'un formulaire HTML extrait de la page Sidjilcom Liferay.
 */
public class FormInfo {
    public int formIndex;
    public String formId;
    public String formName;
    public String action = "";
    public String method = "POST";
    public final Map<String, String> hiddenFields = new LinkedHashMap<>();
    public final List<String> inputNames = new ArrayList<>();
    public String dateInputName;
    public String submitButtonName;
    public String submitButtonValue;

    @Override
    public String toString() {
        return "Form #" + formIndex + " [id=" + formId + ", action=" + action + ", hiddenFields=" + hiddenFields.size() + ", inputs=" + inputNames.size() + "]";
    }
}
