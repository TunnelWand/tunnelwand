package waitlist_test

import (
	"go/parser"
	"go/token"
	"path/filepath"
	"slices"
	"strconv"
	"strings"
	"testing"
)

const module = "tunnelwand-backend/"

// TestDependenciesPointInward holds the layering described in doc.go.
func TestDependenciesPointInward(t *testing.T) {
	const account = module + "internal/app/features/auth/domain"
	const domain = module + "internal/app/features/waitlist/domain"
	// What each inner layer may import besides the standard library.
	allowed := map[string][]string{
		"domain":  {account},
		"usecase": {account, domain},
	}
	// Standard library packages that are still a detail of the outside world.
	outside := []string{"database/sql", "net/http"}

	for layer, extra := range allowed {
		files, err := filepath.Glob(filepath.Join(layer, "*.go"))
		if err != nil || len(files) == 0 {
			t.Fatalf("no files in %s: %v", layer, err)
		}
		for _, file := range files {
			if strings.HasSuffix(file, "_test.go") {
				continue
			}
			parsed, err := parser.ParseFile(token.NewFileSet(), file, nil, parser.ImportsOnly)
			if err != nil {
				t.Fatal(err)
			}
			for _, spec := range parsed.Imports {
				path, err := strconv.Unquote(spec.Path.Value)
				if err != nil {
					t.Fatal(err)
				}
				// Only the standard library has no dot in its first element.
				first, _, _ := strings.Cut(path, "/")
				standard := !strings.Contains(first, ".") && !strings.HasPrefix(path, module)
				if slices.Contains(extra, path) || (standard && !slices.Contains(outside, path)) {
					continue
				}
				t.Errorf("%s imports %s", file, path)
			}
		}
	}
}
