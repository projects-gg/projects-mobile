package gg.projects.mobile.net;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import gg.projects.mobile.content.HttpStatusException;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ProtocolException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** PHONE-058: a download whose line breaks goes on from where it stopped, against a server that cuts transfers. */
public class PatientDownloadTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    /** What the server does with one request (its head, as sent). */
    private interface Answer {
        void to(String request, OutputStream out) throws IOException;
    }

    private ServerSocket mServer;
    private final List<String> mAsked = Collections.synchronizedList(new ArrayList<>());
    private volatile Answer mAnswer;
    private final PatienceTest.FakeClock mClock = new PatienceTest.FakeClock();
    private File mOut;

    @Before
    public void listen() throws Exception {
        mOut = new File(tmp.getRoot(), "client.jar");
        mServer = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        Thread thread = new Thread(() -> {
            while (!mServer.isClosed()) {
                try (Socket socket = mServer.accept()) {
                    String request = head(socket.getInputStream());
                    if (request.isEmpty()) continue;
                    mAsked.add(request);
                    mAnswer.to(request, socket.getOutputStream());
                    socket.getOutputStream().flush();
                } catch (IOException ignored) {
                    // the client went away, or the test is over
                }
            }
        }, "test-server");
        thread.setDaemon(true);
        thread.start();
    }

    @After
    public void stop() throws Exception {
        mServer.close();
    }

    private static String head(InputStream in) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            head.write(b);
            if (b == '\n' && head.toString("US-ASCII").endsWith("\r\n\r\n")) break;
        }
        return head.toString("US-ASCII");
    }

    private static byte[] bytes(int length, long seed) {
        byte[] bytes = new byte[length];
        new Random(seed).nextBytes(bytes);
        return bytes;
    }

    private static void send(OutputStream out, String head, byte[] body, int from, int to) throws IOException {
        out.write(("HTTP/1.1 " + head + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.write(body, from, to - from);
    }

    /** The value of a request header, or null. */
    private static String header(String request, String name) {
        for (String line : request.split("\r\n")) {
            if (line.toLowerCase(Locale.ROOT).startsWith(name.toLowerCase(Locale.ROOT) + ": ")) return line.substring(name.length() + 2);
        }
        return null;
    }

    private static int rangeStart(String request) {
        String range = header(request, "Range");
        return range == null ? 0 : Integer.parseInt(range.substring("bytes=".length(), range.length() - 1));
    }

    /** Serves {@code content} in pieces of {@code piece} bytes: every answer is cut after one. */
    private Answer cutting(byte[] content, int piece, String etag) {
        return (request, out) -> {
            int from = rangeStart(request);
            assertEquals(from == 0 ? null : etag, header(request, "If-Range"));
            String length = "Content-Length: " + (content.length - from) + "\r\nETag: " + etag;
            send(out, from == 0 ? "200 OK\r\n" + length
                    : "206 Partial Content\r\n" + length + "\r\nContent-Range: bytes " + from + "-" + (content.length - 1) + "/" + content.length,
                    content, from, Math.min(content.length, from + piece));
        };
    }

    private void download(List<String> progress) throws IOException {
        try (Patience patience = new Patience(mClock)) {
            PatientDownload.toFile("http://127.0.0.1:" + mServer.getLocalPort() + "/client.jar", mOut, null,
                    (done, total) -> progress.add(done + "/" + total), patience);
        }
    }

    @Test
    public void aCutTransferGoesOnFromWhereItStopped() throws Exception {
        byte[] content = bytes(300_000, 1);
        mAnswer = cutting(content, 100_000, "\"v1\"");
        List<String> progress = new ArrayList<>();
        download(progress);
        assertArrayEquals(content, Files.readAllBytes(mOut.toPath()));
        assertEquals(3, mAsked.size());
        assertEquals("bytes=200000-", header(mAsked.get(2), "Range"));
        assertEquals("identity", header(mAsked.get(2), "Accept-Encoding"));
        assertEquals("0/300000", progress.get(0));
        assertEquals("300000/300000", progress.get(progress.size() - 1));
        assertEquals("every try got further: the waits start over", "[500, 500]", mClock.waited.toString());
    }

    @Test
    public void aDownloadThatKeepsGettingFurtherIsNeverGivenUp() throws Exception {
        byte[] content = bytes(200_000, 2);
        mAnswer = cutting(content, 10_000, "\"v1\"");
        download(new ArrayList<>());
        assertArrayEquals(content, Files.readAllBytes(mOut.toPath()));
        assertEquals(20, mAsked.size());
    }

    @Test
    public void aServerThatDoesNotNameTheFileSendsItWholeAgain() throws Exception {
        byte[] content = bytes(50_000, 3);
        mAnswer = (request, out) -> {
            assertEquals(null, header(request, "Range"));
            send(out, "200 OK\r\nContent-Length: " + content.length, content, 0, mAsked.size() == 1 ? 20_000 : content.length);
        };
        List<String> progress = new ArrayList<>();
        download(progress);
        assertArrayEquals(content, Files.readAllBytes(mOut.toPath()));
        assertEquals(2, mAsked.size());
        assertTrue("the progress goes back to the start", progress.lastIndexOf("0/50000") > 0);
    }

    @Test
    public void aWeakNameIsNotEnoughToGoOn() throws Exception {
        byte[] content = bytes(50_000, 4);
        mAnswer = (request, out) -> {
            assertEquals(null, header(request, "Range"));
            send(out, "200 OK\r\nETag: W/\"v1\"\r\nContent-Length: " + content.length, content, 0, mAsked.size() == 1 ? 20_000 : content.length);
        };
        download(new ArrayList<>());
        assertArrayEquals(content, Files.readAllBytes(mOut.toPath()));
    }

    @Test
    public void aFileThatChangedMeanwhileStartsOver() throws Exception {
        byte[] before = bytes(60_000, 5);
        byte[] after = bytes(40_000, 6);
        mAnswer = (request, out) -> {
            boolean first = mAsked.size() == 1;
            byte[] content = first ? before : after;
            // If-Range no longer matches: the server answers with the whole new file.
            send(out, "200 OK\r\nETag: \"" + (first ? "old" : "new") + "\"\r\nContent-Length: " + content.length, content, 0, first ? 30_000 : after.length);
        };
        download(new ArrayList<>());
        assertEquals("\"old\"", header(mAsked.get(1), "If-Range"));
        assertArrayEquals(after, Files.readAllBytes(mOut.toPath()));
    }

    @Test
    public void aPartTheServerRefusesStartsOver() throws Exception {
        byte[] content = bytes(60_000, 7);
        mAnswer = (request, out) -> {
            if (header(request, "Range") != null) {
                send(out, "416 Range Not Satisfiable\r\nContent-Length: 0", content, 0, 0);
            } else {
                send(out, "200 OK\r\nETag: \"v1\"\r\nContent-Length: " + content.length, content, 0, mAsked.size() == 1 ? 30_000 : content.length);
            }
        };
        download(new ArrayList<>());
        assertEquals(3, mAsked.size());
        assertArrayEquals(content, Files.readAllBytes(mOut.toPath()));
    }

    @Test
    public void aMissingFileIsToldAtOnceAndWritesNothing() throws Exception {
        for (String status : new String[]{"404 Not Found", "410 Gone"}) {
            mAsked.clear();
            mAnswer = (request, out) -> send(out, status + "\r\nContent-Length: 4", "gone".getBytes(StandardCharsets.US_ASCII), 0, 4);
            try {
                download(new ArrayList<>());
                fail(status);
            } catch (FileNotFoundException expected) {
                // the signal the mirror's fallback and the optional files wait for
            }
            assertEquals(1, mAsked.size());
        }
        assertFalse(mOut.exists());
        assertTrue(mClock.waited.isEmpty());
    }

    @Test
    public void aRefusalIsToldAtOnceAndABusyServerAskedAgain() throws Exception {
        byte[] content = bytes(1_000, 8);
        mAnswer = (request, out) -> send(out, "403 Forbidden\r\nContent-Length: 0", content, 0, 0);
        try {
            download(new ArrayList<>());
            fail("403");
        } catch (HttpStatusException e) {
            assertEquals(403, e.status);
        }
        assertEquals(1, mAsked.size());

        mAsked.clear();
        mAnswer = (request, out) -> {
            if (mAsked.size() < 3) send(out, "503 Service Unavailable\r\nContent-Length: 0", content, 0, 0);
            else send(out, "200 OK\r\nContent-Length: " + content.length, content, 0, content.length);
        };
        download(new ArrayList<>());
        assertArrayEquals(content, Files.readAllBytes(mOut.toPath()));
        assertEquals("[500, 1000]", mClock.waited.toString());
    }

    @Test
    public void aFileThatNeverGetsFurtherEndsWithTheCut() throws Exception {
        byte[] content = bytes(10_000, 9);
        mAnswer = (request, out) -> send(out, "200 OK\r\nContent-Length: " + content.length, content, 0, 5_000);
        try {
            download(new ArrayList<>());
            fail("half a file taken for the whole");
        } catch (ProtocolException e) {
            assertTrue(e.getMessage(), e.getMessage().startsWith("cut at 5000"));
        }
        // The first try got further than nothing, so its seven more tries start after it.
        assertEquals(8, mAsked.size());
    }

    @Test
    public void readsWhereAPartStarts() {
        assertTrue(PatientDownload.startsAt("bytes 1000-1999/2000", 1000));
        assertFalse(PatientDownload.startsAt("bytes 1000-1999/2000", 100));
        assertFalse(PatientDownload.startsAt("bytes 0-1999/2000", 1000));
        assertFalse(PatientDownload.startsAt(null, 0));
    }
}
