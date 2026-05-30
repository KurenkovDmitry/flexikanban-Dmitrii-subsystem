package app

import (
 "strings"
 "testing"
)

func TestExternalValidateRequiredText(t *testing.T) {
 t.Parallel()

 tooLong := strings.Repeat("a", maxTitleLen+1)
 control := "bad" + string(rune(1))
 cases := []struct {
 name string
 value string
 maxLen int
 wantErr bool
 }{
 {name: "ok-trims", value: " Alpha ", maxLen: maxTitleLen, wantErr: false},
 {name: "empty-after-trim", value: " ", maxLen: maxTitleLen, wantErr: true},
 {name: "too-long", value: tooLong, maxLen: maxTitleLen, wantErr: true},
 {name: "html-tag", value: "<b>Alpha</b>", maxLen: maxTitleLen, wantErr: true},
 {name: "invalid-control", value: control, maxLen: maxTitleLen, wantErr: true},
 {name: "cyrillic-ok", value: "Project 123", maxLen: maxTitleLen, wantErr: false},
 }

 for _, tc := range cases {
 tc := tc
 t.Run(tc.name, func(t *testing.T) {
 t.Parallel()
 got, err := validateRequiredText(tc.value, tc.maxLen)
 if tc.wantErr {
 if err == nil {
 t.Fatalf("input.value=%q expected.error=true actual.error=nil", tc.value)
 }
 return
 }
 if err != nil {
 t.Fatalf("input.value=%q expected.error=nil actual.error=%v", tc.value, err)
 }
 if got != strings.TrimSpace(tc.value) {
 t.Fatalf("input.value=%q expected.normalized=%q actual.normalized=%q", tc.value, strings.TrimSpace(tc.value), got)
 }
 })
 }
}

func TestExternalValidateOptionalText(t *testing.T) {
 t.Parallel()

 valuePtr := new(string)
 *valuePtr = " Comment "
 got, err := validateOptionalText(valuePtr, maxCommentLen)
 if err != nil {
 t.Fatalf("expected.error=nil actual.error=%v", err)
 }
 if got == nil {
 t.Fatalf("expected.non-nil result")
 }
 if *got != "Comment" {
 t.Fatalf("expected.normalized=Comment actual.normalized=%q", *got)
 }

 var nilValue *string
 got, err = validateOptionalText(nilValue, maxCommentLen)
 if err != nil {
 t.Fatalf("input.value=nil expected.error=nil actual.error=%v", err)
 }
 if got != nil {
 t.Fatalf("input.value=nil expected.result=nil actual.result=%v", got)
 }
}

func TestExternalValidateBoardStyle(t *testing.T) {
 t.Parallel()

 style := map[string]interface{}{"theme": "light", "density": "compact"}
 got, err := validateBoardStyle(style)
 if err != nil {
 t.Fatalf("expected.error=nil actual.error=%v", err)
 }
 if got["theme"] != "light" {
 t.Fatalf("expected.theme=light actual.theme=%v", got["theme"])
 }

 oversized := map[string]interface{}{"blob": strings.Repeat("x", maxBoardStyleBytes+64)}
 if _, err := validateBoardStyle(oversized); err == nil {
 t.Fatalf("input.payload>maxBoardStyleBytes expected.error actual.error=nil")
 }
}

func TestExternalValidateURL(t *testing.T) {
 t.Parallel()

 valid := " https://example.com/path?q=1 "
 got, err := validateURL(valid, maxFileURLLen)
 if err != nil {
 t.Fatalf("input.url=%q expected.error=nil actual.error=%v", valid, err)
 }
 if got != strings.TrimSpace(valid) {
 t.Fatalf("input.url=%q expected.normalized=%q actual.normalized=%q", valid, strings.TrimSpace(valid), got)
 }

 if _, err := validateURL("notaurl", maxFileURLLen); err == nil {
 t.Fatalf("input.url=notaurl expected.error actual.error=nil")
 }
}

func TestExternalValidateRoleList(t *testing.T) {
 t.Parallel()

 roles := []string{" admin ", "viewer", "admin"}
 got, err := validateRoleList(roles)
 if err != nil {
 t.Fatalf("input.roles=%v expected.error=nil actual.error=%v", roles, err)
 }
 if len(got) != 2 {
 t.Fatalf("input.roles=%v expected.size=2 actual.size=%d", roles, len(got))
 }
 if got[0] != "admin" {
 t.Fatalf("expected.first=admin actual.first=%s", got[0])
 }
 if got[1] != "viewer" {
 t.Fatalf("expected.second=viewer actual.second=%s", got[1])
 }

 bad := []string{"ok", ""}
 if _, err := validateRoleList(bad); err == nil {
 t.Fatalf("input.roles=%v expected.error actual.error=nil", bad)
 }

 script := []string{"<script>alert(1)</script>"}
 if _, err := validateRoleList(script); err == nil {
 t.Fatalf("input.roles=%v expected.error actual.error=nil", script)
 }
}

func TestExternalContainsInvalidControl(t *testing.T) {
 t.Parallel()

 if containsInvalidControl("hello\nworld") {
 t.Fatalf("input.newline expected.invalid=false actual.invalid=true")
 }
 if !containsInvalidControl("bad" + string(rune(2))) {
 t.Fatalf("input.control-char expected.invalid=true actual.invalid=false")
 }
}
