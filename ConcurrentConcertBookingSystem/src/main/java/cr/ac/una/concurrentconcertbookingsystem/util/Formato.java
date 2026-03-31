package cr.ac.una.concurrentconcertbookingsystem.util;

import java.text.DecimalFormat;
import java.text.ParsePosition;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.regex.Pattern;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TextInputControl;

/**
 *
 * @author ccarranza
 */
public class Formato {

    private static Formato INSTANCE = null;

    public DateTimeFormatter formatDateShort = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT);
    public DateTimeFormatter formatDateMedium = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);
    public DecimalFormat decimalFormat = new DecimalFormat("#,###,###,##0.00");

    private Formato() {
    }

    private static void createInstance() {
        if (INSTANCE == null) {
            synchronized (Formato.class) {
                if (INSTANCE == null) {
                    INSTANCE = new Formato();
                }
            }
        }
    }

    public static Formato getInstance() {
        if (INSTANCE == null) {
            createInstance();
        }
        return INSTANCE;
    }

    @Override
    public Object clone() throws CloneNotSupportedException {
        throw new CloneNotSupportedException();
    }

    public TextFormatter twoDecimalFormat() {
        TextFormatter numericFormat = new TextFormatter<>(c
                -> {
            if (c.getControlNewText().isEmpty()) {
                return c;
            }
            if (c.getControlNewText().contains(",")) {
                ParsePosition parsePosition = new ParsePosition(0);
                Object object = decimalFormat.parse(c.getControlNewText(), parsePosition);

                if (object == null || parsePosition.getIndex() < c.getControlNewText().length()) {
                    return null;
                } else {
                    Pattern validDoubleText = Pattern.compile("^[0-9]*+(\\.[0-9]{0,2})?$");
                    if (validDoubleText.matcher(c.getControlNewText().replace(",", "")).matches()) {
                        return c;
                    } else {
                        return null;
                    }
                }
            } else {
                Pattern validDoubleText = Pattern.compile("^[0-9]*+(\\.[0-9]{0,2})?$");
                if (validDoubleText.matcher(c.getControlNewText().replace(",", "")).matches()) {
                    return c;
                } else {
                    return null;
                }
            }
        });
        return numericFormat;
    }

    public TextFormatter integerFormat() {
        TextFormatter numericFormat = new TextFormatter<>(c
                -> {
            if (c.getControlNewText().isEmpty()) {
                return c;
            }

            Pattern validDoubleText = Pattern.compile("\\d+");
            if (validDoubleText.matcher(c.getControlNewText()).matches()) {
                return c;
            } else {
                return null;
            }
        });
        return numericFormat;
    }

    public TextFormatter<String> cedulaFormat(int maxLength) {
        return new TextFormatter<>(c -> {
            String newText = c.getControlNewText();

            if (newText.isEmpty()) {
                return c;
            }

            if (maxLength > 0 && newText.length() > maxLength) {
                return null;
            }

            if (!newText.matches("[0-9-]*")) {
                return null;
            }

            if (newText.contains("--")) {
                return null;
            }

            if (newText.startsWith("-") || newText.endsWith("-")) {
                return null;
            }

            long hyphens = newText.chars().filter(ch -> ch == '-').count();
            if (hyphens > 2) {
                return null;
            }

            return c;
        });
    }

    public TextFormatter letrasFormat(Integer maxLength) {
        TextFormatter<String> letrasFormat = new TextFormatter<>(c -> {
            if (c.getControlNewText().isEmpty()) {
                return c;
            }
            if (maxLength > 0) {
                if (((TextInputControl) c.getControl()).getLength() >= maxLength && !c.isDeleted()) {
                    return null;
                }
                if (c.getText().length() > maxLength && !c.isDeleted()) {
                    return null;
                }
            }
            //c.setText(c.getText().replaceAll("[^a-zA-Z ]", ""));
            if (c.getControlNewText().matches(".*[^a-zA-Z ].*")) {
                return null;
            }
            if (c.getControlNewText().matches(".*\\s{2,}.*")) {
                return null;
            }
            return c;

        });
        return letrasFormat;
    }

    public TextFormatter maxLengthFormat(Integer length) {
        TextFormatter maxLengthFormat = new TextFormatter<>(c
                -> {
            if (c.getControlNewText().isEmpty()) {
                return c;
            }

            if (((TextInputControl) c.getControl()).getLength() >= length && !c.isDeleted()) {
                return null;
            }
            if (c.getText().length() > length && !c.isDeleted()) {
                return null;
            }
            return c;
        });
        return maxLengthFormat;
    }

    public javafx.scene.control.TextFormatter<String> alphaNumericFormat(int maxLength) {
        java.util.function.UnaryOperator<javafx.scene.control.TextFormatter.Change> filter = change -> {
            String newText = change.getControlNewText();

            if (newText.length() <= maxLength && newText.matches("[A-Za-z0-9]*")) {
                return change;
            }
            return null;
        };
        return new javafx.scene.control.TextFormatter<>(filter);
    }

public static boolean isEmailBasic(String email) {
        if (email == null) {
            return false;
        }
        String e = email.trim();
        if (e.isEmpty()) {
            return false;
        }

        int at = e.indexOf('@');
        if (at <= 0) {
            return false;
        }

        String domain = e.substring(at + 1);
        if (domain.isEmpty() || domain.contains("..")) {
            return false;
        }

        int lastDot = domain.lastIndexOf('.');
        if (lastDot <= 0 || lastDot == domain.length() - 1) {
            return false;
        }

        String local = e.substring(0, at);
        String tld = domain.substring(lastDot + 1);
        if (local.length() > 64 || e.length() > 254 || tld.length() < 2) {
            return false;
        }

        return true;
    }

// TextFormatter para email
    public javafx.scene.control.TextFormatter<String> emailTextFormatter(int maxLength) {
        return new javafx.scene.control.TextFormatter<>(change -> {
            String next = change.getControlNewText();
            if (next == null) {
                return change;
            }
            if (maxLength > 0 && next.length() > maxLength) {
                return null;
            }
            return next.matches("[A-Za-z0-9._%+\\-@]*") ? change : null;
        });
    }

    public TextFormatter<String> passwordFormat(int maxLength) {
        return new TextFormatter<>(change -> {
            String next = change.getControlNewText();
            if (next == null) {
                return change;
            }
            if (maxLength > 0 && next.length() > maxLength) {
                return null;
            }
            // letras, números y símbolos comunes
            return next.matches("[A-Za-z0-9!@#$%^&*()_+\\-=?.,:;{}\\[\\]~]*") ? change : null;
        });
    }

    public TextFormatter<String> observationFormat(int maxLength) {
        return new TextFormatter<>(change -> {
            if (change == null) {
                return null;
            }
            String next = change.getControlNewText();
            if (next == null) {
                return change;
            }
            next = next.replaceAll("\\R", " ");
            if (maxLength > 0 && next.length() > maxLength) {
                return null;
            }
            if (!next.matches("[\\p{L}\\p{N}\\p{Punct} ]*")) {
                return null;
            }
            change.setText(change.getText() != null ? change.getText().replaceAll("\\R", " ") : null);
            return change;
        });
    }

}
