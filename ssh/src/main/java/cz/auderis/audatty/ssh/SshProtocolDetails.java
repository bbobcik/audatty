package cz.auderis.audatty.ssh;

import org.apache.sshd.common.kex.KexProposalOption;
import org.apache.sshd.common.session.SessionContext;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A display-safe summary of SSH negotiation. */
public record SshProtocolDetails(String serverIdentification, Map<String, String> algorithms,
                                 List<String> advertisedMarkers) {
    public SshProtocolDetails {
        algorithms = Collections.unmodifiableMap(new LinkedHashMap<>(algorithms));
        advertisedMarkers = List.copyOf(advertisedMarkers);
    }

    static SshProtocolDetails from(SessionContext session) {
        var algorithms = new LinkedHashMap<String, String>();
        add(session, algorithms, KexProposalOption.ALGORITHMS, "Key exchange");
        add(session, algorithms, KexProposalOption.SERVERKEYS, "Host key algorithm");
        add(session, algorithms, KexProposalOption.C2SENC, "Cipher (client to server)");
        add(session, algorithms, KexProposalOption.S2CENC, "Cipher (server to client)");
        add(session, algorithms, KexProposalOption.C2SMAC, "MAC (client to server)");
        add(session, algorithms, KexProposalOption.S2CMAC, "MAC (server to client)");
        add(session, algorithms, KexProposalOption.C2SCOMP, "Compression (client to server)");
        add(session, algorithms, KexProposalOption.S2CCOMP, "Compression (server to client)");
        String identification = session.getServerVersion();
        String version = identification == null ? "" : identification.split(" ", 2)[0];
        String kex = session.getServerKexProposals().get(KexProposalOption.ALGORITHMS);
        var markers = kex == null ? List.<String>of() : Arrays.stream(kex.split(","))
                .filter(value -> value.equals("ext-info-s") || value.equals("kex-strict-s-v00@openssh.com"))
                .distinct().toList();
        return new SshProtocolDetails(isProtocolToken(version) ? version : "", algorithms, markers);
    }

    private static void add(SessionContext session, Map<String, String> algorithms,
                            KexProposalOption option, String label) {
        String value = session.getNegotiatedKexParameter(option);
        if (isProtocolToken(value)) algorithms.put(label, value);
    }

    static boolean isProtocolToken(String value) {
        return value != null && value.matches("[a-zA-Z0-9@._+\\-]{1,128}");
    }
}
