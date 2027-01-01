package presentation

import (
	"context"
	"time"

	"github.com/cloudwego/hertz/pkg/app"
	"github.com/cloudwego/hertz/pkg/protocol/consts"
)

const (
	StatusSuccess = "success"
	StatusError   = "error"
	StatusWarning = "warning"
)

type BaseResponse struct {
	Status    string      `json:"status"`
	Message   string      `json:"message"`
	Timestamp string      `json:"timestamp"`
	Data      interface{} `json:"data,omitempty"`
}

type ListData struct {
	Items      interface{} `json:"items"`
	Pagination *Pagination `json:"pagination,omitempty"`
}

type Pagination struct {
	Page        int  `json:"page"`
	PerPage     int  `json:"per_page"`
	Total       int  `json:"total"`
	TotalPages  int  `json:"total_pages"`
	HasNext     bool `json:"has_next"`
	HasPrevious bool `json:"has_previous"`
}

func Success(message string, data interface{}) BaseResponse {
	return BaseResponse{
		Status:    StatusSuccess,
		Message:   message,
		Timestamp: time.Now().UTC().Format(time.RFC3339),
		Data:      data,
	}
}

func SuccessWithoutData(message string) BaseResponse {
	return BaseResponse{
		Status:    StatusSuccess,
		Message:   message,
		Timestamp: time.Now().UTC().Format(time.RFC3339),
	}
}

func List(message string, items interface{}, pagination *Pagination) BaseResponse {
	return BaseResponse{
		Status:    StatusSuccess,
		Message:   message,
		Timestamp: time.Now().UTC().Format(time.RFC3339),
		Data: ListData{
			Items:      items,
			Pagination: pagination,
		},
	}
}

func SendSuccess(_ context.Context, c *app.RequestContext, message string, data interface{}) {
	c.JSON(consts.StatusOK, Success(message, data))
}

func SendCreated(_ context.Context, c *app.RequestContext, message string, data interface{}) {
	c.JSON(consts.StatusCreated, Success(message, data))
}

func SendList(_ context.Context, c *app.RequestContext, message string, items interface{}, pagination *Pagination) {
	c.JSON(consts.StatusOK, List(message, items, pagination))
}
