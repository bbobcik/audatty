package cz.auderis.audatty.app.policy;

/**
 * Defines the contract for session policy context source integrations in terminal policy code.
 */

public interface SessionPolicyContextSource {

    SessionPolicyContext policyContext();

}
