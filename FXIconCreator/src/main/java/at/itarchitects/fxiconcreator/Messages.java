package at.itarchitects.fxiconcreator;

import java.text.MessageFormat;
import java.util.ResourceBundle;

/** Texts of the user interface in the language of the system, English if there is no translation. */
final class Messages {

    static final ResourceBundle BUNDLE = ResourceBundle.getBundle("i18n.messages",
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));

    private Messages() {
    }

    static String get(String key, Object... arguments) {
        String text = BUNDLE.getString(key);
        return arguments.length == 0 ? text : new MessageFormat(text.replace("'", "''")).format(arguments);
    }
}
