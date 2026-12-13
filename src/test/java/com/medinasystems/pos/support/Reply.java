package com.medinasystems.pos.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import com.jayway.jsonpath.JsonPath;

/** A response of a node's API: its status and its JSON body, read with JSON paths. */
public record Reply(int status, String body) {

    public <T> T read(String path) {
        return JsonPath.read(body, path);
    }

    public long readLong(String path) {
        return this.<Number>read(path).longValue();
    }

    public BigDecimal readMoney(String path) {
        return new BigDecimal(this.<Object>read(path).toString());
    }

    /** Fails with the body as message unless the status is 2xx. */
    public Reply ok() {
        assertThat(status).as(body).isBetween(200, 299);
        return this;
    }
}
