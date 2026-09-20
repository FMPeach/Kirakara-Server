package org.kirakara.server.publication;

class CatalogPublicationException extends RuntimeException {

    CatalogPublicationException(String message) {
        super(message);
    }

    CatalogPublicationException(String message, Throwable cause) {
        super(message, cause);
    }
}
