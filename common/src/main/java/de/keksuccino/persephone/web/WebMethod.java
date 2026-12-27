package de.keksuccino.persephone.web;

/**
 * The HTTP methods a {@link WebRequest} can use.
 */
public enum WebMethod {

    GET(true),
    HEAD(true),
    POST(false),
    PUT(true),
    PATCH(false),
    DELETE(true),
    OPTIONS(true);

    private final boolean repeatable;

    WebMethod(boolean repeatable) {
        this.repeatable = repeatable;
    }

    /**
     * @return If sending the same request twice has the same effect as sending it once, so it is safe to try it again after a failure.
     */
    public boolean isRepeatable() {
        return this.repeatable;
    }

}
