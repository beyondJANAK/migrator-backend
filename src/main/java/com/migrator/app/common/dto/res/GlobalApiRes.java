package com.migrator.app.common.dto.res;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class GlobalApiRes<T> implements Serializable {
    private boolean success;
    private String message;
    private String responseCode;
    private T data;
}
