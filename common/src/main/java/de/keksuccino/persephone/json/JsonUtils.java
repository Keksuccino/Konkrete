package de.keksuccino.persephone.json;

import java.io.File;
import java.net.URI;
import java.util.List;

public class JsonUtils {

    public static List<String> getJsonValueByPath(String jsonString, String jsonParsingPath) {
        return JaywayJsonPathUtils.getJsonValueByPath(jsonString, jsonParsingPath);
    }

    public static List<String> getJsonValueByPath(File jsonFile, String jsonParsingPath) {
        return JaywayJsonPathUtils.getJsonValueByPath(jsonFile, jsonParsingPath);
    }

    public static List<String> getJsonValueByPath(URI jsonUrl, String jsonParsingPath) {
        return JaywayJsonPathUtils.getJsonValueByPath(jsonUrl, jsonParsingPath);
    }

}
