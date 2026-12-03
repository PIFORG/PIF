import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { PageHeadingComponent } from './page-heading.component';

describe('PageHeadingComponent', () => {
  let fixture: ComponentFixture<PageHeadingComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PageHeadingComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(PageHeadingComponent);
    fixture.componentRef.setInput('title', 'Terminal');
    fixture.detectChanges();
  });

  it('rend un titre compact sans description par défaut', () => {
    const title = fixture.debugElement.query(By.css('.title'));
    expect(title.nativeElement.textContent.trim()).toBe('Terminal');
    expect(fixture.debugElement.query(By.css('.description'))).toBeNull();
  });

  it('affiche une description courte quand fournie', () => {
    fixture.componentRef.setInput('description', 'Prix · ordres · risque');
    fixture.detectChanges();
    const desc = fixture.debugElement.query(By.css('.description'));
    expect(desc.nativeElement.textContent.trim()).toBe('Prix · ordres · risque');
  });
});
