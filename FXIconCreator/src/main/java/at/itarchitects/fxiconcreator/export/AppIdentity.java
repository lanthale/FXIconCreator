package at.itarchitects.fxiconcreator.export;

import java.util.regex.Pattern;

/** Name and reverse-DNS id of the app the icon belongs to. Linux uses the id as file name. */
public record AppIdentity(String name, String id) {

    private static final Pattern ID = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_-]*){2,}");

    public AppIdentity {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("The app name is missing");
        }
        if (!isValidId(id)) {
            throw new IllegalArgumentException("Not a valid app id: " + id);
        }
        name = name.strip();
    }

    public static boolean isValidId(String id) {
        return id != null && id.length() <= 255 && ID.matcher(id).matches();
    }
}
