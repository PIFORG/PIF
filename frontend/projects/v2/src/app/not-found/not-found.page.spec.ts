import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { expect, it } from 'vitest';
import { NotFoundPage } from './not-found.page';

it('names the address that leads nowhere, without its query, and offers the way back', async () => {
  TestBed.configureTestingModule({ providers: [provideRouter([{ path: '**', component: NotFoundPage }])] });
  const harness = await RouterTestingHarness.create('/inconnue?token=secret');
  const root = harness.routeNativeElement!;
  expect(root.textContent).toContain('/inconnue');
  expect(root.textContent).not.toContain('secret');
  expect(root.querySelector('a')!.getAttribute('href')).toBe('/dashboard');
});
