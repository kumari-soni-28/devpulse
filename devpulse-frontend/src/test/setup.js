import '@testing-library/jest-dom';

class ResizeObserverMock {
  observe() {}
  unobserve() {}
  disconnect() {}
}

globalThis.ResizeObserver = ResizeObserverMock;
globalThis.URL.createObjectURL = () => 'blob:mock-url';
globalThis.URL.revokeObjectURL = () => {};

if (typeof HTMLAnchorElement !== 'undefined') {
  HTMLAnchorElement.prototype.click = () => {};
}
