import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { AuthService } from '@pif/core/auth/auth.service';
import { ShellComponent } from './shell.component';

describe('frame of the pages', () => {
  it('does not ask to sign in again when it is the server that is stopped', async () => {
    const down = signal(true);
    const resume = vi.fn().mockImplementation(() => Promise.resolve(down.set(false)));
    const auth = { status: signal('unauthenticated'), user: () => null, resume, get serverUnreachable() { return down(); } };
    TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: AuthService, useValue: auth }] });
    const go = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const shell = TestBed.createComponent(ShellComponent);
    await shell.whenStable();
    const el = shell.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Le serveur ne répond pas');
    expect(go).not.toHaveBeenCalled();

    el.querySelector<HTMLButtonElement>('.gate button')!.click();
    await shell.whenStable();
    expect(resume).toHaveBeenCalled();
    expect(go).toHaveBeenCalledWith('/login?returnTo=%2F', { replaceUrl: true });
  });
});
