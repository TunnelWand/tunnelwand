package presentation

import (
	"context"
	"time"

	"github.com/cloudwego/hertz/pkg/app"
	"github.com/cloudwego/hertz/pkg/protocol/consts"
)

const (
	ErrCodeBadRequest    = "BAD_REQUEST"
	ErrCodeValidation    = "VALIDATION_ERROR"
	ErrCodeNotFound      = "NOT_FOUND"
	ErrCodeConflict      = "CONFLICT"
	ErrCodeUnauthorized  = "UNAUTHORIZED"
	ErrCodeForbidden     = "FORBIDDEN"
	ErrCodeInternalError = "INTERNAL_ERROR"
	ErrCodeRateLimited   = "RATE_LIMIT_EXCEEDED"
	ErrCodeNotSupported  = "NOT_SUPPORTED"
	ErrCodeUnavailable   = "SERVICE_UNAVAILABLE"
)

type ErrorData struct {
	ErrorCode    string            `json:"error_code"`
	ErrorDetails []ValidationError `json:"error_details,omitempty"`
}

type ValidationError struct {
	Field         string `json:"field"`
	Message       string `json:"message"`
	RejectedValue string `json:"rejected_value,omitempty"`
}

func Error(message string, errorCode string) BaseResponse {
	return BaseResponse{
		Status:    StatusError,
		Message:   message,
		Timestamp: time.Now().UTC().Format(time.RFC3339),
		Data: ErrorData{
			ErrorCode: errorCode,
		},
	}
}

func ValidationErrors(message string, details []ValidationError) BaseResponse {
	return BaseResponse{
		Status:    StatusError,
		Message:   message,
		Timestamp: time.Now().UTC().Format(time.RFC3339),
		Data: ErrorData{
			ErrorCode:    ErrCodeValidation,
			ErrorDetails: details,
		},
	}
}

func SendBadRequest(_ context.Context, c *app.RequestContext, message string) {
	c.JSON(consts.StatusBadRequest, Error(message, ErrCodeBadRequest))
}

func SendUnauthorized(_ context.Context, c *app.RequestContext, message string) {
	c.JSON(consts.StatusUnauthorized, Error(message, ErrCodeUnauthorized))
}

func SendNotFound(_ context.Context, c *app.RequestContext, message string) {
	c.JSON(consts.StatusNotFound, Error(message, ErrCodeNotFound))
}

func SendConflict(_ context.Context, c *app.RequestContext, message string) {
	c.JSON(consts.StatusConflict, Error(message, ErrCodeConflict))
}

func SendValidationErrors(_ context.Context, c *app.RequestContext, message string, details []ValidationError) {
	c.JSON(consts.StatusBadRequest, ValidationErrors(message, details))
}

func SendForbidden(_ context.Context, c *app.RequestContext, message string) {
	c.JSON(consts.StatusForbidden, Error(message, ErrCodeForbidden))
}

func SendInternalError(_ context.Context, c *app.RequestContext, message string) {
	c.JSON(consts.StatusInternalServerError, Error(message, ErrCodeInternalError))
}
