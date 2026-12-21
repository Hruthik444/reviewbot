package com.reviewbot.service;

import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import java.util.ArrayList;
import java.util.List;


@Service
public class GitHubClient {

    @Value("${github.app.id}")
    private String appId;

    @Value("${github.app.private-key-path}")
    private String privateKeyPath;

    private final ConcurrentMap<Long, CachedToken> tokenCache =
            new ConcurrentHashMap<>();

    private record CachedToken(String token, Instant expiresAt) {}

    public String createJwt() throws Exception {

        PrivateKey privateKey = loadPrivateKey();

        Instant now = Instant.now();

        return Jwts.builder()
                .issuer(appId)
                .issuedAt(Date.from(now.minusSeconds(60)))
                .expiration(Date.from(now.plusSeconds(540)))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    private PrivateKey loadPrivateKey() throws Exception {
        String pem = Files.readString(Path.of(privateKeyPath));

        pem = pem
                .replace("-----BEGIN RSA PRIVATE KEY-----", "")
                .replace("-----END RSA PRIVATE KEY-----", "")
                .replaceAll("\\s", "");

        byte[] pkcs1Bytes = Base64.getDecoder().decode(pem);

        // Wrap PKCS#1 data inside a PKCS#8 structure
        byte[] pkcs8Header = new byte[]{
                0x30, (byte) 0x82,
                (byte) ((pkcs1Bytes.length + 22) >> 8),
                (byte) (pkcs1Bytes.length + 22),
                0x02, 0x01, 0x00,
                0x30, 0x0D,
                0x06, 0x09,
                0x2A, (byte) 0x86, 0x48, (byte) 0x86,
                (byte) 0xF7, 0x0D, 0x01, 0x01, 0x01,
                0x05, 0x00,
                0x04, (byte) 0x82,
                (byte) (pkcs1Bytes.length >> 8),
                (byte) pkcs1Bytes.length
        };

        byte[] pkcs8Bytes = new byte[pkcs8Header.length + pkcs1Bytes.length];

        System.arraycopy(pkcs8Header, 0, pkcs8Bytes, 0, pkcs8Header.length);
        System.arraycopy(pkcs1Bytes, 0, pkcs8Bytes, pkcs8Header.length, pkcs1Bytes.length);

        KeyFactory keyFactory = KeyFactory.getInstance("RSA");

        return keyFactory.generatePrivate(new PKCS8EncodedKeySpec(pkcs8Bytes));
    }


    public String getInstallationToken(long installationId) throws Exception {

        CachedToken cached = tokenCache.get(installationId);

        // Reuse token if it has more than 5 minutes remaining
        if (cached != null &&
                cached.expiresAt().isAfter(Instant.now().plusSeconds(300))) {
            return cached.token();
        }

        String jwt = createJwt();

        String url = "https://api.github.com/app/installations/"
                + installationId + "/access_tokens";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + jwt)
                .header("X-GitHub-Api-Version", "2022-11-28")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpClient client = HttpClient.newHttpClient();

        HttpResponse<String> response = client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        if (response.statusCode() != 201) {
            throw new RuntimeException(
                    "Failed to generate installation token: " + response.body()
            );
        }

        JsonNode json = new ObjectMapper().readTree(response.body());

        String token = json.get("token").asString();
        Instant expiresAt = Instant.parse(json.get("expires_at").asString());

        tokenCache.put(
                installationId,
                new CachedToken(token, expiresAt)
        );

        return token;
    }

    public List<PrFile> listPullRequestFiles(
            String owner,
            String repo,
            int prNumber,
            String installationToken
    ) throws Exception {

        List<PrFile> files = new ArrayList<>();

        HttpClient client = HttpClient.newHttpClient();
        ObjectMapper mapper = new ObjectMapper();

        int page = 1;

        while (true) {

            String url = "https://api.github.com/repos/"
                    + owner + "/" + repo
                    + "/pulls/" + prNumber
                    + "/files?per_page=100&page=" + page;

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Accept", "application/vnd.github+json")
                    .header("Authorization", "Bearer " + installationToken)
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .GET()
                    .build();

            HttpResponse<String> response = client.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            if (response.statusCode() != 200) {
                throw new RuntimeException(
                        "Failed to fetch PR files: " + response.body()
                );
            }

            JsonNode jsonArray = mapper.readTree(response.body());

            if (!jsonArray.isArray() || jsonArray.isEmpty()) {
                break;
            }

            for (JsonNode file : jsonArray) {

                JsonNode patchNode = file.get("patch");

                String patch = patchNode == null
                        ? null
                        : patchNode.asString();

                files.add(new PrFile(
                        file.get("filename").asString(),
                        file.get("status").asString(),
                        file.get("additions").asInt(),
                        file.get("deletions").asInt(),
                        patch
                ));
            }

            page++;
        }

        return files;
    }
}
