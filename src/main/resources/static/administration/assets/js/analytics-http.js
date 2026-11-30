"use strict";
(function (global) {
    const loginMessage = "로그인이 만료되었거나 로그인 화면으로 이동했습니다. 다시 로그인한 뒤 분석 화면을 새로고침해 주세요.";
    const types = {
        json: type => /^application\/(?:[\w.-]+\+)?json$/.test(type),
        excel: type => type === "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        csv: type => type === "text/csv",
        report: type => type === "text/html" || type === "application/xhtml+xml"
    };
    async function request(url, options, format = "json") {
        let response;
        try { response = await global.fetch(url, options); }
        catch (error) {
            if (error.name === "AbortError") throw error;
            throw new Error("서버와 연결하지 못했습니다. 네트워크 상태를 확인한 뒤 다시 시도해 주세요.");
        }
        if (response.redirected || response.status === 401) throw new Error(loginMessage);
        if (response.status === 403) throw new Error("이 분석을 조회하거나 출력할 권한이 없습니다. 로그인 계정과 관리자 권한을 확인해 주세요. (HTTP 403)");
        if (!response.ok) {
            let message = "요청을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요. (HTTP " + response.status + ")";
            try { const body = await response.json(); if (typeof body.message === "string" && body.message.trim() && body.message !== "Internal Server Error") message = body.message; } catch (_) {}
            throw new Error(message);
        }
        const type = (response.headers.get("content-type") || "").split(";")[0].trim().toLowerCase();
        if (!types[format]?.(type)) throw new Error("예상한 분석 응답 대신 다른 형식의 응답을 받았습니다. 로그인 상태를 확인하고 화면을 새로고침한 뒤 다시 시도해 주세요. " + (format === "json" ? "조회 결과는 갱신하지 않았습니다." : "파일은 저장하지 않았습니다."));
        return response;
    }
    async function json(response) {
        try { return await response.json(); }
        catch (error) {
            if (error.name === "AbortError") throw error;
            throw new Error("집계 응답을 읽지 못했습니다. 화면을 새로고침한 뒤 다시 조회해 주세요. 문제가 반복되면 서버 응답을 확인해야 합니다.");
        }
    }
    async function report(response, kind) {
        const html = await response.text();
        if (!html.includes('data-analytics-report="' + kind + '"')) throw new Error("분석 보고서 대신 다른 웹페이지가 반환되었습니다. 로그인 상태를 확인하고 다시 조회해 주세요. 보고서는 출력하거나 저장하지 않았습니다.");
        return html;
    }
    global.AnalyticsHttp = { request, json, report };
})(window);
