package cz.auderis.audatty.app.semantic;

/**
 * Defines the contract for session semantic state source integrations in semantic session code.
 */

public interface SessionSemanticStateSource {

    SessionSemanticSnapshot snapshot();

}
