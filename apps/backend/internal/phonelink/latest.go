package phonelink

import (
	"context"
	"sync"
)

// latest tells listeners the newest value of something. Only the newest
// matters, so it replaces one a slow listener hasn't read yet.
type latest[T any] struct {
	mutex     sync.Mutex
	listeners map[chan T]bool
}

func newLatest[T any]() *latest[T] {
	return &latest[T]{listeners: map[chan T]bool{}}
}

func (values *latest[T]) tell(value T) {
	values.mutex.Lock()
	defer values.mutex.Unlock()
	for listener := range values.listeners {
		select {
		case <-listener:
		default:
		}
		listener <- value
	}
}

// listen returns current and every value told until ctx ends. Call it under
// the lock that guards the value, or a change in between goes missing.
func (values *latest[T]) listen(ctx context.Context, current T) <-chan T {
	listener := make(chan T, 1)
	listener <- current
	values.mutex.Lock()
	defer values.mutex.Unlock()
	values.listeners[listener] = true
	context.AfterFunc(ctx, func() {
		values.mutex.Lock()
		defer values.mutex.Unlock()
		delete(values.listeners, listener)
		close(listener)
	})
	return listener
}
