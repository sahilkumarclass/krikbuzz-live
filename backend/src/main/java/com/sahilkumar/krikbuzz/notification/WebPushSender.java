package com.sahilkumar.krikbuzz.notification;

import com.sahilkumar.krikbuzz.config.AppProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.security.Security;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import nl.martijndwars.webpush.Encoding;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import nl.martijndwars.webpush.Urgency;
import org.apache.http.client.methods.HttpPost;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.stereotype.Component;

/** Encrypts a message and signs it with VAPID using the web-push library, then sends it with a client that has timeouts. */
@Component
public class WebPushSender {

    private static final int TTL_SECONDS = 60;

    private static final Set<String> CONTROLLED_BY_CLIENT = Set.of("content-length", "host", "connection");

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final PushService service;

    public WebPushSender(AppProperties props) throws GeneralSecurityException {
        if (!props.vapid().configured()) {
            this.service = null;
            return;
        }
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
        this.service = new PushService(props.vapid().publicKey(), props.vapid().privateKey(), props.vapid().subject());
    }

    public boolean isConfigured() {
        return service != null;
    }

    /** @return the push service's HTTP status */
    public int send(PushSubscriptionStore.Subscription s, String payload) throws Exception {
        Notification notification = Notification.builder().endpoint(s.endpoint()).userPublicKey(s.p256dh()).userAuth(s.auth())
                .payload(payload).ttl(TTL_SECONDS).urgency(Urgency.HIGH).build();
        HttpPost prepared = service.preparePost(notification, Encoding.AES128GCM);
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(s.endpoint())).timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.ofByteArray(prepared.getEntity().getContent().readAllBytes()));
        Arrays.stream(prepared.getAllHeaders()).filter(h -> !CONTROLLED_BY_CLIENT.contains(h.getName().toLowerCase()))
                .forEach(h -> request.header(h.getName(), h.getValue()));
        return http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
