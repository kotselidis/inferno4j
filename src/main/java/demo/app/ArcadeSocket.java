package demo.app;

import java.nio.ByteOrder;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import io.quarkus.websockets.next.OnBinaryMessage;
import io.quarkus.websockets.next.OnClose;
import io.quarkus.websockets.next.OnOpen;
import io.quarkus.websockets.next.WebSocket;
import io.quarkus.websockets.next.WebSocketConnection;
import io.vertx.core.buffer.Buffer;
import jakarta.inject.Inject;

/** Keys and mouse in, pictures and news out. The connection comes as a parameter: an injected one does not work on the GPU thread. */
@WebSocket(path = "/play")
public class ArcadeSocket {

    private static final Map<String, Screen> SCREENS = new ConcurrentHashMap<>();

    @Inject
    Arcade arcade;

    @Inject
    ObjectMapper json;

    /** A page. It says when it has drawn a picture, so that a slow one is not flooded. */
    private static final class Screen implements Arcade.Page {
        private final WebSocketConnection connection;
        private final ObjectMapper json;
        private final AtomicInteger underWay = new AtomicInteger();
        private String last = "";

        Screen(WebSocketConnection connection, ObjectMapper json) {
            this.connection = connection;
            this.json = json;
        }

        @Override
        public boolean ready() {
            return underWay.get() < 3;
        }

        @Override
        public void picture(byte[] picture) {
            underWay.incrementAndGet();
            connection.sendBinary(Buffer.buffer(picture)).subscribe().with(done -> { }, failed -> { });
        }

        @Override
        public void news(Arcade.News news) {
            try {
                String text = json.writeValueAsString(news);
                if (!text.equals(last)) {
                    last = text;
                    connection.sendText(text).subscribe().with(done -> { }, failed -> { });
                }
            } catch (JacksonException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    @OnOpen
    void open(WebSocketConnection connection) {
        var screen = new Screen(connection, json);
        SCREENS.put(connection.id(), screen);
        arcade.watch(screen);
    }

    @OnClose
    void close(WebSocketConnection connection) {
        var screen = SCREENS.remove(connection.id());
        if (screen != null) {
            arcade.leave(screen);
        }
    }

    /** One byte: a picture was drawn. Twelve: what is held down, a weapon or -1, and the way of the mouse. */
    @OnBinaryMessage
    void hear(WebSocketConnection connection, Buffer message) {
        var screen = SCREENS.get(connection.id());
        if (screen == null) {
            return;
        }
        if (message.length() == 1) {
            screen.underWay.updateAndGet(n -> Math.max(n - 1, 0));
        } else if (message.length() == 12) {
            var numbers = java.nio.ByteBuffer.wrap(message.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
            arcade.control(screen, numbers.getShort(), numbers.getShort(), numbers.getFloat(), numbers.getFloat());
        }
    }
}
