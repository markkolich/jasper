import { reactive } from 'vue';

// The one-line confirmation shown under the header after a change ("Your changes were saved.").
// A notice lasts until the next navigation; one raised just before navigating (after creating or
// deleting a user) is shown on the page navigated to instead.
export const notice = reactive({ message: null, next: null });

export function notify(message) {
  notice.message = message;
}

export function notifyAfterNavigation(message) {
  notice.next = message;
}

// Called by the router after every navigation.
export function advance() {
  notice.message = notice.next;
  notice.next = null;
}
