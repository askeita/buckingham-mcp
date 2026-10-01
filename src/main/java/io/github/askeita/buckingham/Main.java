package io.github.askeita.buckingham;

import java.util.concurrent.CountDownLatch;

import io.modelcontextprotocol.server.McpSyncServer;

public final class Main {
    private static final long CLOSE_TIMEOUT_MS = 2000;

    private Main() {}

    public static void main(String[] args) throws InterruptedException {
        if (Cli.handles(args)) {
            System.exit(Cli.run(args, System.out, System.err));
        }
        // stdout carries the protocol; anything else must go to stderr
        var protocolOut = new ProtocolIo.AtomicOutput(System.out);
        System.setOut(System.err);
        CountDownLatch inputClosed = new CountDownLatch(1);
        McpSyncServer server = McpServer.start(
                new ProtocolIo.ValidatingInput(System.in, protocolOut, inputClosed::countDown, ProtocolIo.EOF_DRAIN_MS), protocolOut);
        inputClosed.await();
        // closeGracefully() can block when the client left mid-handshake, so bound it and then exit regardless
        Thread closer = new Thread(server::closeGracefully, "close-server");
        closer.setDaemon(true);
        closer.start();
        closer.join(CLOSE_TIMEOUT_MS);
        System.exit(0);
    }
}
