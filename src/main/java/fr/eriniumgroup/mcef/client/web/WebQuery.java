package fr.eriniumgroup.mcef.client.web;

/** A single request for one browser context. Responses can be offered from any thread; CEF delivery is deferred. */
public interface WebQuery {
    String request();
    boolean persistent();
    boolean isActive();
    /** A nonpersistent success is terminal. Persistent successes deliver ordered updates until closed. */
    boolean success(String response);
    /** Terminal failure. Messages are sent to the page; do not include private exception details. */
    boolean failure(int code,String message);
    /** Runs once on the client thread when this query completes, fails, is cancelled, navigates or closes. */
    void onClosed(Runnable callback);
}
