package com.sahilkumar.krikbuzz.ai.provider;

/** Adapter over one model provider. Implementations make a single attempt; retries and timeouts belong to the gateway. */
public interface LlmClient {

    String providerName();

    /** @return the raw reply, which callers must treat as untrusted text that is probably JSON */
    String complete(String system, String user, int maxTokens);
}
