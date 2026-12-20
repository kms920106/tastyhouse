package com.tastyhouse.crossapp.support;

public record ApiResult(
    String actor,
    int status,
    String code,
    String body
) {

    public boolean isOk() {
        return status == 200;
    }
}
