package com.johnson.habit.response;

import lombok.Data;

@Data
public class SuccessResponse<T> {
    private int statusCode;
    private String message;
    private T data;

    public static <T> SuccessResponse<T> ok(String message, T data) {
        SuccessResponse<T> response = new SuccessResponse<>();
        response.setStatusCode(200);
        response.setMessage(message);
        response.setData(data);
        return response;
    }


}
