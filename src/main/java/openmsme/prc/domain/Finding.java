package openmsme.prc.domain;

/**
 * Something the operator has to see. A BLOCKER means the paper cannot be
 * scored, or the verdict cannot be released; a WARNING means the verdict stands
 * but something about it needs checking. Nothing is ever swallowed: every
 * missing rating, unknown subject and unverified figure appears here.
 */
public record Finding(Severity severity, String message) {

    public enum Severity { BLOCKER, WARNING }

    public static Finding blocker(String message) {
        return new Finding(Severity.BLOCKER, message);
    }

    public static Finding warning(String message) {
        return new Finding(Severity.WARNING, message);
    }
}
