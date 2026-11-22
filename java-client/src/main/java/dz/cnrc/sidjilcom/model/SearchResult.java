package dz.cnrc.sidjilcom.model;

/**
 * Encapsule le résultat d'une recherche Personne Physique sur le portail Sidjilcom (CNRC).
 */
public class SearchResult {

    /** Message textuel exact ciblé par la spécification */
    public static final String EXACT_NO_RESULT_MESSAGE = "Erreur:il n'y a pas de résultat pour les critères sélectionnés.";

    private final boolean noResultFound;
    private final boolean success;
    private final String alertText;
    private final String formattedResult;
    private final int statusCode;
    private final String details;

    public SearchResult(boolean noResultFound, boolean success, String alertText, String formattedResult, int statusCode, String details) {
        this.noResultFound = noResultFound;
        this.success = success;
        this.alertText = alertText;
        this.formattedResult = formattedResult;
        this.statusCode = statusCode;
        this.details = details;
    }

    public static SearchResult noResult(String alertText, int statusCode) {
        return new SearchResult(
                true,
                true,
                alertText != null ? alertText : EXACT_NO_RESULT_MESSAGE,
                EXACT_NO_RESULT_MESSAGE,
                statusCode,
                "Critères testés : aucun commerçant ne correspond aux critères sélectionnés."
        );
    }

    public static SearchResult found(String details, int statusCode) {
        return new SearchResult(
                false,
                true,
                "Résultat trouvé",
                details != null ? details : "Commerçant trouvé",
                statusCode,
                details
        );
    }

    public static SearchResult error(String errorMessage, int statusCode) {
        return new SearchResult(
                false,
                false,
                errorMessage,
                "Erreur : " + errorMessage,
                statusCode,
                errorMessage
        );
    }

    public boolean isNoResultFound() {
        return noResultFound;
    }

    public boolean isSuccess() {
        return success;
    }

    public String getAlertText() {
        return alertText;
    }

    public String getFormattedResult() {
        return formattedResult;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getDetails() {
        return details;
    }

    @Override
    public String toString() {
        return "SearchResult{" +
                "noResult=" + noResultFound +
                ", result='" + formattedResult + '\'' +
                ", status=" + statusCode +
                '}';
    }
}
